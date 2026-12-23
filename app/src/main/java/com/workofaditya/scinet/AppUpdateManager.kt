package com.workofaditya.scinet

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class AppUpdateInfo(
    val version: String,
    val releaseName: String,
    val releaseNotes: String,
    val downloadUrl: String
)

internal data class UpdateDownloadResult(
    val downloadId: Long,
    val alreadyInProgress: Boolean
)

internal sealed class AppUpdateCheckResult {
    data class UpdateAvailable(val update: AppUpdateInfo) : AppUpdateCheckResult()
    object UpToDate : AppUpdateCheckResult()
    data class Failed(val message: String) : AppUpdateCheckResult()
}

internal object AppUpdateManager {
    private const val UPDATE_METADATA_URL =
        "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/update.json"
    private const val PREFERENCES_NAME = "scinet_app_updates"
    private const val KEY_DOWNLOAD_ID = "download_id"
    private const val KEY_PENDING_INSTALL_URI = "pending_install_uri"
    private const val KEY_PERMISSION_PROMPTED = "install_permission_prompted"
    private const val NOTIFICATION_CHANNEL_ID = "app_updates"
    private const val INSTALL_NOTIFICATION_ID = 7402
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    fun checkForUpdate(context: Context): AppUpdateInfo? =
        (checkForUpdateStatus(context) as? AppUpdateCheckResult.UpdateAvailable)?.update

    fun checkForUpdateStatus(context: Context): AppUpdateCheckResult {
        return try {
            val request = Request.Builder()
                .url(UPDATE_METADATA_URL)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use AppUpdateCheckResult.Failed(
                        "GitHub returned HTTP ${response.code} while checking for updates."
                    )
                }

                val body = response.body?.string()
                    ?: return@use AppUpdateCheckResult.Failed("GitHub returned an empty update response.")
                val json = JSONObject(body)

                val latestVersion = json.optString("version").trim()
                val downloadUrl = json.optString("downloadUrl").trim()
                if (!isValidVersion(latestVersion) || !isValidDownloadUrl(downloadUrl)) {
                    return@use AppUpdateCheckResult.Failed("The update information is incomplete or invalid.")
                }

                val currentVersion = context.packageManager
                    .getPackageInfo(context.packageName, 0)
                    .versionName
                    ?.trim()
                    .orEmpty()
                if (currentVersion.isBlank()) {
                    return@use AppUpdateCheckResult.Failed("Could not read the installed app version.")
                }

                if (!isNewerVersion(latestVersion, currentVersion)) {
                    return@use AppUpdateCheckResult.UpToDate
                }

                AppUpdateCheckResult.UpdateAvailable(
                    AppUpdateInfo(
                        version = latestVersion,
                        releaseName = json.optString("releaseName").ifBlank {
                            "SciNET Link $latestVersion"
                        },
                        releaseNotes = json.optString("releaseNotes"),
                        downloadUrl = downloadUrl
                    )
                )
            }
        } catch (error: Exception) {
            AppUpdateCheckResult.Failed(
                error.message?.takeIf { it.isNotBlank() }
                    ?: "Could not check for updates. Check your connection and try again."
            )
        }
    }

    fun openDownloadInBrowser(context: Context, update: AppUpdateInfo) {
        require(isValidDownloadUrl(update.downloadUrl)) {
            "The release does not contain a valid APK download URL."
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        context.startActivity(intent)
    }

    fun enqueueDownload(context: Context, update: AppUpdateInfo): UpdateDownloadResult {
        require(isValidDownloadUrl(update.downloadUrl)) {
            "The release does not contain a valid APK download URL."
        }

        val preferences = preferences(context)
        val existingId = preferences.getLong(KEY_DOWNLOAD_ID, -1L)
        if (existingId > 0L && isDownloadActive(context, existingId)) {
            return UpdateDownloadResult(existingId, alreadyInProgress = true)
        }
        if (!preferences.getString(KEY_PENDING_INSTALL_URI, null).isNullOrBlank()) {
            return UpdateDownloadResult(existingId, alreadyInProgress = true)
        }

        val safeVersion = update.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val request = DownloadManager.Request(Uri.parse(update.downloadUrl)).apply {
            setTitle("SciNET Link $safeVersion")
            setDescription("Downloading the SciNET Link update")
            setMimeType(APK_MIME_TYPE)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
            setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "scinet-link-update-$safeVersion-${System.currentTimeMillis()}.apk"
            )
        }

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val downloadId = manager.enqueue(request)
        preferences.edit()
            .putLong(KEY_DOWNLOAD_ID, downloadId)
            .apply()
        return UpdateDownloadResult(downloadId, alreadyInProgress = false)
    }

    fun onDownloadCompleted(context: Context, downloadId: Long) {
        val preferences = preferences(context)
        if (downloadId <= 0L || preferences.getLong(KEY_DOWNLOAD_ID, -1L) != downloadId) {
            return
        }

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        manager.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                val downloadedUri = manager.getUriForDownloadedFile(downloadId) ?: return
                preferences.edit()
                    .remove(KEY_DOWNLOAD_ID)
                    .putString(KEY_PENDING_INSTALL_URI, downloadedUri.toString())
                    .apply()

                if (MainActivity.isAppVisible) {
                    handlePendingInstall(context)
                } else {
                    showInstallNotification(context)
                }
            } else {
                val reason = cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                )
                preferences.edit()
                    .remove(KEY_DOWNLOAD_ID)
                    .apply()
                if (MainActivity.isAppVisible) {
                    Toast.makeText(
                        context,
                        "SciNET Link update download failed (error $reason).",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun handlePendingInstall(context: Context) {
        val preferences = preferences(context)
        val uriString = preferences.getString(KEY_PENDING_INSTALL_URI, null) ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            if (preferences.getBoolean(KEY_PERMISSION_PROMPTED, false)) {
                preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, false).apply()
                Toast.makeText(
                    context,
                    "Allow SciNET Link to install updates, then return to the app.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, true).apply()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settingsIntent) }
                .onFailure {
                    preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, false).apply()
                    Toast.makeText(
                        context,
                        "Enable permission to install apps from SciNET Link in Android Settings.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            return
        }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uriString), APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        runCatching { context.startActivity(installIntent) }
            .onSuccess {
                preferences.edit()
                    .remove(KEY_PENDING_INSTALL_URI)
                    .putBoolean(KEY_PERMISSION_PROMPTED, false)
                    .apply()
            }
            .onFailure {
                Toast.makeText(
                    context,
                    "The APK was downloaded, but Android could not open the installer.",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun showInstallNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "App updates",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            INSTALL_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("SciNET Link update downloaded")
            .setContentText("Tap to continue with installation.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching { manager.notify(INSTALL_NOTIFICATION_ID, notification) }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private fun isDownloadActive(context: Context, downloadId: Long): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query().setFilterById(downloadId))?.use { cursor ->
            if (!cursor.moveToFirst()) return false
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            return status == DownloadManager.STATUS_PENDING ||
                status == DownloadManager.STATUS_RUNNING ||
                status == DownloadManager.STATUS_PAUSED
        }
        return false
    }

    private fun isValidDownloadUrl(value: String): Boolean {
        val uri = Uri.parse(value)
        return uri.scheme == "https" &&
            uri.host == "github.com" &&
            uri.path.orEmpty().contains("/releases/download/")
    }

    internal fun isValidVersion(value: String): Boolean = parseVersion(value) != null

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val latestVersion = parseVersion(latest) ?: return false
        val currentVersion = parseVersion(current) ?: return false

        val count = maxOf(latestVersion.numbers.size, currentVersion.numbers.size)
        for (index in 0 until count) {
            val latestPart = latestVersion.numbers.getOrElse(index) { 0L }
            val currentPart = currentVersion.numbers.getOrElse(index) { 0L }
            if (latestPart != currentPart) return latestPart > currentPart
        }

        if (latestVersion.preRelease == null) return currentVersion.preRelease != null
        if (currentVersion.preRelease == null) return false
        return comparePreRelease(latestVersion.preRelease, currentVersion.preRelease) > 0
    }

    private data class ParsedVersion(
        val numbers: List<Long>,
        val preRelease: List<String>?
    )

    private fun parseVersion(value: String): ParsedVersion? {
        val match = Regex(
            """^v?(\d+(?:\.\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""",
            RegexOption.IGNORE_CASE
        ).matchEntire(value.trim()) ?: return null

        val numbers = match.groupValues[1].split(".").map {
            it.toLongOrNull() ?: return null
        }
        val preRelease = match.groupValues[2]
            .takeIf { it.isNotBlank() }
            ?.split(".")
        return ParsedVersion(numbers, preRelease)
    }

    private fun comparePreRelease(first: List<String>, second: List<String>): Int {
        for (index in 0 until maxOf(first.size, second.size)) {
            val left = first.getOrNull(index) ?: return -1
            val right = second.getOrNull(index) ?: return 1
            val leftNumber = left.toLongOrNull()
            val rightNumber = right.toLongOrNull()
            val comparison = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left.compareTo(right)
            }
            if (comparison != 0) return comparison
        }
        return 0
    }
}
