package com.workofaditya.scinet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Copyright
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

private const val GITHUB_PROFILE_URL = "https://github.com/WorkofAditya"
private const val GITHUB_REPOSITORY_URL = "https://github.com/WorkofAditya/SciNET-Link"
private const val GITHUB_AVATAR_URL = "https://avatars.githubusercontent.com/u/167089638?v=4"
private const val ISSUES_URL = "https://github.com/WorkofAditya/SciNET-Link/issues/new"
private const val CHANGELOG_RAW_URL = "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/CHANGELOG.md"
private const val LICENSE_RAW_URL = "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/LICENSE"
private const val COPYRIGHT_RAW_URL = "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/COPYRIGHT"
private const val TRADEMARKS_RAW_URL = "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/TRADEMARKS"
private const val DEVELOPER_AVATAR_CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
private const val MAX_LOG_DISPLAY_CHARS = 48_000

private enum class AboutSheet {
    CHANGELOG,
    LOGS,
    LICENSES,
    LICENSE,
    COPYRIGHT,
    TRADEMARKS
}

private val AboutBackground = Color(0xFF080B10)
private val AboutPanel = Color(0xF0111720)
private val AboutBorder = Color(0xFF293644)
private val AboutPrimaryText = Color(0xFFF0F4F8)
private val AboutSecondaryText = Color(0xFF8996A4)

private val profileHttpClient by lazy { OkHttpClient() }

@Composable
internal fun AboutScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        @Suppress("DEPRECATION")
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "Unknown" }
    }
    val panelShape = RoundedCornerShape(20.dp)
    var activeSheet by remember { mutableStateOf<AboutSheet?>(null) }
    var changelogLoading by remember { mutableStateOf(false) }
    var changelogMarkdown by remember { mutableStateOf<String?>(null) }
    var changelogError by remember { mutableStateOf<String?>(null) }
    var changelogReloadKey by remember { mutableStateOf(0) }
    var documentLoading by remember { mutableStateOf(false) }
    var documentMarkdown by remember { mutableStateOf<String?>(null) }
    var documentError by remember { mutableStateOf<String?>(null) }
    var documentReloadKey by remember { mutableStateOf(0) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateCheckLoading by remember { mutableStateOf(false) }
    var updateCheckMessage by remember { mutableStateOf<String?>(null) }
    var networkLogs by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()
    val logListState = rememberLazyListState()
    val displayedLogLines = remember(networkLogs) {
        networkLogs.ifBlank { "No network activity recorded yet." }.lineSequence().toList()
    }
    val sheetMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.74f

    BackHandler(enabled = activeSheet != null) {
        activeSheet = when (activeSheet) {
            AboutSheet.LICENSE,
            AboutSheet.COPYRIGHT,
            AboutSheet.TRADEMARKS -> AboutSheet.LICENSES
            else -> null
        }
    }

    LaunchedEffect(activeSheet, changelogReloadKey) {
        if (activeSheet == AboutSheet.CHANGELOG) {
            changelogLoading = true
            changelogError = null
            try {
                changelogMarkdown = withContext(Dispatchers.IO) {
                    fetchChangelogMarkdown()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                changelogError = error.message ?: "Could not load the changelog."
            } finally {
                changelogLoading = false
            }
        }
    }

    LaunchedEffect(activeSheet, documentReloadKey) {
        val document = when (activeSheet) {
            AboutSheet.LICENSE -> "License" to LICENSE_RAW_URL
            AboutSheet.COPYRIGHT -> "Copyright" to COPYRIGHT_RAW_URL
            AboutSheet.TRADEMARKS -> "Trademarks" to TRADEMARKS_RAW_URL
            else -> null
        } ?: return@LaunchedEffect

        documentLoading = true
        documentMarkdown = null
        documentError = null
        try {
            documentMarkdown = withContext(Dispatchers.IO) {
                fetchAboutDocument(document.second, document.first)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            documentError = error.message ?: "Could not load the document."
        } finally {
            documentLoading = false
        }
    }

    LaunchedEffect(activeSheet) {
        if (activeSheet == AboutSheet.LOGS) {
            val updates = Channel<String>(Channel.UNLIMITED)
            val subscription = withContext(Dispatchers.IO) {
                NetworkLogStore.observe(context) { entry -> updates.trySend(entry) }
            }
            networkLogs = subscription.initialText.takeLast(MAX_LOG_DISPLAY_CHARS)

            try {
                for (entry in updates) {
                    val batch = buildString {
                        append(entry)
                        while (true) {
                            val next = updates.tryReceive().getOrNull() ?: break
                            append(next)
                        }
                    }
                    networkLogs = (networkLogs + batch).takeLast(MAX_LOG_DISPLAY_CHARS)
                }
            } finally {
                subscription.close()
                updates.close()
            }
        }
    }

    LaunchedEffect(activeSheet, displayedLogLines.size) {
        if (activeSheet == AboutSheet.LOGS && displayedLogLines.isNotEmpty()) {
            logListState.scrollToItem(displayedLogLines.lastIndex)
        }
    }

    val sheetTitle = when (activeSheet) {
        AboutSheet.LOGS -> "Network Logs"
        AboutSheet.CHANGELOG -> "SciNET-Link Changelog"
        AboutSheet.LICENSES -> "Legal documents"
        AboutSheet.LICENSE -> "License"
        AboutSheet.COPYRIGHT -> "Copyright"
        AboutSheet.TRADEMARKS -> "Trademarks"
        null -> ""
    }

    Dialog(
        onDismissRequest = {
            if (activeSheet != null) activeSheet = null else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = AboutBackground
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = AboutPrimaryText
                            )
                        }
                        Text(
                            text = "About",
                            color = AboutPrimaryText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp)
                            .padding(top = 22.dp, bottom = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.scinet_logo),
                                contentDescription = "SciNET-Link logo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(104.dp)
                                    .clip(RoundedCornerShape(28.dp))
                            )
                            Text(
                                text = "SciNET-Link",
                                color = AboutPrimaryText,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Beyond the noise of networks,\nconnection finds its own way.",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "DEVELOPER",
                                color = AboutSecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp
                            )

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, AboutBorder, panelShape)
                                    .clickable { openAboutUrl(context, GITHUB_PROFILE_URL) },
                                shape = panelShape,
                                color = AboutPanel
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    DeveloperAvatar()

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(-5.dp)
                                    ) {
                                        Text(
                                            text = "Adityasinh Sodha",
                                            color = AboutPrimaryText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "@WorkofAditya",
                                            color = AboutSecondaryText,
                                            fontSize = 12.sp
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = "Open GitHub profile",
                                        tint = AboutSecondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "DEVELOPMENT",
                                color = AboutSecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp
                            )

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, AboutBorder, panelShape),
                                shape = panelShape,
                                color = AboutPanel
                            ) {
                                Column {
                                    AboutActionRow(
                                        icon = Icons.Outlined.Code,
                                        title = "GitHub",
                                        description = "Browse the source code and repository",
                                        onClick = { openAboutUrl(context, GITHUB_REPOSITORY_URL) }
                                    )
                                    AboutRowDivider()
                                    AboutActionRow(
                                        icon = Icons.Outlined.BugReport,
                                        title = "Issues / Features",
                                        description = "Report a bug or suggest an improvement",
                                        onClick = { openAboutUrl(context, ISSUES_URL) }
                                    )
                                    AboutRowDivider()
                                    AboutActionRow(
                                        icon = Icons.Outlined.History,
                                        title = "Changelog",
                                        description = "Read release notes and recent changes",
                                        trailingIcon = Icons.Outlined.ChevronRight,
                                        onClick = { activeSheet = AboutSheet.CHANGELOG }
                                    )
                                    AboutRowDivider()
                                    AboutActionRow(
                                        icon = Icons.Outlined.Policy,
                                        title = "License",
                                        description = "View the license, copyright and trademark terms",
                                        trailingIcon = Icons.Outlined.ChevronRight,
                                        onClick = { activeSheet = AboutSheet.LICENSES }
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "APPLICATION",
                                color = AboutSecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp
                            )

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, AboutBorder, panelShape),
                                shape = panelShape,
                                color = AboutPanel
                            ) {
                                Column {
                                    AboutActionRow(
                                        icon = Icons.Outlined.SystemUpdateAlt,
                                        title = if (availableUpdate != null) "Download new version" else "App version",
                                        description = when {
                                            updateCheckLoading -> "Checking for updates…"
                                            availableUpdate != null -> "Version ${availableUpdate!!.version} is available. Tap to download."
                                            updateCheckMessage != null -> updateCheckMessage.orEmpty()
                                            else -> "Installed v$version · Tap to check for updates"
                                        },
                                        trailingIcon = Icons.Outlined.ChevronRight,
                                        onClick = {
                                            val update = availableUpdate
                                            if (update != null) {
                                                runCatching {
                                                    AppUpdateManager.openDownloadInBrowser(context, update)
                                                }.onFailure { error ->
                                                    Toast.makeText(
                                                        context,
                                                        error.message ?: "Could not open the APK download.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            } else if (!updateCheckLoading) {
                                                coroutineScope.launch {
                                                    updateCheckLoading = true
                                                    updateCheckMessage = null
                                                    when (val result = withContext(Dispatchers.IO) {
                                                        AppUpdateManager.checkForUpdateStatus(context)
                                                    }) {
                                                        is AppUpdateCheckResult.UpdateAvailable -> {
                                                            availableUpdate = result.update
                                                        }
                                                        AppUpdateCheckResult.UpToDate -> {
                                                            availableUpdate = null
                                                            updateCheckMessage = "You're up to date · v$version"
                                                        }
                                                        is AppUpdateCheckResult.Failed -> {
                                                            availableUpdate = null
                                                            updateCheckMessage = result.message
                                                        }
                                                    }
                                                    updateCheckLoading = false
                                                }
                                            }
                                        }
                                    )
                                    AboutRowDivider()
                                    AboutActionRow(
                                        icon = Icons.Outlined.ListAlt,
                                        title = "Logs",
                                        description = "View live network diagnostics for this session",
                                        trailingIcon = Icons.Outlined.ChevronRight,
                                        onClick = { activeSheet = AboutSheet.LOGS }
                                    )
                                }
                            }
                        }

                        Text(
                            text = "© 2026 Adityasinh Sodha. All rights reserved.",
                            color = AboutSecondaryText,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = activeSheet != null,
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(animationSpec = tween(200)),
                    exit = fadeOut(animationSpec = tween(160))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.58f))
                            .clickable { activeSheet = null }
                    )
                }

                AnimatedVisibility(
                    visible = activeSheet != null,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(
                        animationSpec = tween(360, easing = FastOutSlowInEasing)
                    ) { it } + fadeIn(animationSpec = tween(240)),
                    exit = slideOutVertically(
                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                    ) { it } + fadeOut(animationSpec = tween(180))
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 360.dp, max = sheetMaxHeight),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = Color(0xFF171E27)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 360.dp, max = sheetMaxHeight)
                                .padding(horizontal = 22.dp)
                                .padding(top = 10.dp, bottom = 8.dp)
                                .navigationBarsPadding()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(AboutSecondaryText.copy(alpha = 0.62f))
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(bottom = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = sheetTitle,
                                    color = AboutPrimaryText,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (activeSheet == AboutSheet.LOGS) {
                                        IconButton(
                                            onClick = {
                                                coroutineScope.launch {
                                                    val logs = withContext(Dispatchers.IO) {
                                                        NetworkLogStore.read(context)
                                                    }
                                                    copyNetworkLogs(context, logs)
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = "Copy all network logs",
                                                tint = AboutSecondaryText
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            activeSheet = when (activeSheet) {
                                                AboutSheet.LICENSE,
                                                AboutSheet.COPYRIGHT,
                                                AboutSheet.TRADEMARKS -> AboutSheet.LICENSES
                                                else -> null
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Close sheet",
                                            tint = AboutSecondaryText
                                        )
                                    }
                                }
                            }

                            when {
                                activeSheet == AboutSheet.LOGS -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    ) {
                                        Text(
                                            text = "LIVE · APP NETWORK DIAGNOSTICS",
                                            color = AboutSecondaryText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 1.1.sp,
                                            modifier = Modifier.padding(bottom = 10.dp)
                                        )
                                        LazyColumn(
                                            state = logListState,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color(0xFF0C1219)),
                                            contentPadding = PaddingValues(14.dp)
                                        ) {
                                            itemsIndexed(displayedLogLines) { _, line ->
                                                Text(
                                                    text = line,
                                                    color = Color(0xFFD2DCE6),
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    lineHeight = 15.sp,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }

                                activeSheet == AboutSheet.LICENSES -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = "DOCUMENTS",
                                            color = AboutSecondaryText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 1.1.sp,
                                            modifier = Modifier.padding(bottom = 10.dp)
                                        )
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, AboutBorder, RoundedCornerShape(16.dp)),
                                            shape = RoundedCornerShape(16.dp),
                                            color = AboutBackground
                                        ) {
                                            Column {
                                                AboutActionRow(
                                                    icon = Icons.Outlined.Policy,
                                                    title = "License",
                                                    description = "GNU General Public License version 3.0",
                                                    trailingIcon = Icons.Outlined.ChevronRight,
                                                    onClick = { activeSheet = AboutSheet.LICENSE }
                                                )
                                                AboutRowDivider()
                                                AboutActionRow(
                                                    icon = Icons.Outlined.Copyright,
                                                    title = "Copyright",
                                                    description = "Ownership and third-party notices",
                                                    trailingIcon = Icons.Outlined.ChevronRight,
                                                    onClick = { activeSheet = AboutSheet.COPYRIGHT }
                                                )
                                                AboutRowDivider()
                                                AboutActionRow(
                                                    icon = Icons.Outlined.LocalOffer,
                                                    title = "Trademarks",
                                                    description = "Use of the SciNET-Link name and branding",
                                                    trailingIcon = Icons.Outlined.ChevronRight,
                                                    onClick = { activeSheet = AboutSheet.TRADEMARKS }
                                                )
                                            }
                                        }
                                    }
                                }

                                (activeSheet == AboutSheet.CHANGELOG && changelogLoading) ||
                                    (isLegalDocumentSheet(activeSheet) && documentLoading) -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            color = AboutSecondaryText,
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }

                                (activeSheet == AboutSheet.CHANGELOG && changelogError != null) ||
                                    (isLegalDocumentSheet(activeSheet) && documentError != null) -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = if (isLegalDocumentSheet(activeSheet)) {
                                                documentError.orEmpty()
                                            } else {
                                                changelogError.orEmpty()
                                            },
                                            color = AboutSecondaryText,
                                            fontSize = 14.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        TextButton(
                                            onClick = {
                                                if (isLegalDocumentSheet(activeSheet)) {
                                                    documentReloadKey++
                                                } else {
                                                    changelogReloadKey++
                                                }
                                            }
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                }

                                activeSheet == AboutSheet.CHANGELOG && changelogMarkdown != null -> {
                                    MarkdownPreview(
                                        markdown = changelogMarkdown.orEmpty(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        maxHeight = (sheetMaxHeight - 112.dp).coerceAtLeast(180.dp),
                                        bodyTextColor = "#FFFFFF"
                                    )
                                }

                                isLegalDocumentSheet(activeSheet) && documentMarkdown != null -> {
                                    MarkdownPreview(
                                        markdown = documentMarkdown.orEmpty(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        maxHeight = (sheetMaxHeight - 112.dp).coerceAtLeast(180.dp),
                                        bodyTextColor = "#FFFFFF"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun fetchChangelogMarkdown(): String {
    val request = Request.Builder()
        .url(CHANGELOG_RAW_URL)
        .header("User-Agent", "SciNET-Link")
        .header("Cache-Control", "no-cache")
        .get()
        .build()

    return profileHttpClient.newCall(request).execute().use { response ->
        check(response.isSuccessful) {
            "GitHub could not load the changelog (HTTP " + response.code + ")."
        }
        response.body?.string()?.takeIf { it.isNotBlank() }
            ?: error("The changelog is empty.")
    }
}

private suspend fun fetchAboutDocument(url: String, title: String): String {
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", "SciNET-Link")
        .header("Cache-Control", "no-cache")
        .get()
        .build()

    return profileHttpClient.newCall(request).execute().use { response ->
        check(response.isSuccessful) {
            "GitHub could not load $title (HTTP ${response.code})."
        }
        response.body?.string()?.takeIf { it.isNotBlank() }
            ?: error("$title is empty.")
    }
}

private fun isLegalDocumentSheet(sheet: AboutSheet?): Boolean =
    sheet == AboutSheet.LICENSE ||
        sheet == AboutSheet.COPYRIGHT ||
        sheet == AboutSheet.TRADEMARKS

@Composable
private fun DeveloperAvatar() {
    val context = LocalContext.current
    var avatar by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(context) {
        val cacheFile = File(File(context.filesDir, "scinet-profile"), "developer-avatar.png")
        val cachedAvatar = withContext(Dispatchers.IO) {
            runCatching {
                if (cacheFile.isFile) BitmapFactory.decodeFile(cacheFile.absolutePath)?.asImageBitmap()
                else null
            }.getOrNull()
        }
        avatar = cachedAvatar

        val shouldRefresh = withContext(Dispatchers.IO) {
            !cacheFile.isFile ||
                System.currentTimeMillis() - cacheFile.lastModified() > DEVELOPER_AVATAR_CACHE_TTL_MS
        }
        if (shouldRefresh) {
            val refreshedAvatar = withContext(Dispatchers.IO) {
                downloadDeveloperAvatar(cacheFile)
            }
            if (refreshedAvatar != null) avatar = refreshedAvatar
        }
    }

    Surface(
        modifier = Modifier.size(36.dp),
        shape = CircleShape,
        color = Color(0xFF202B36)
    ) {
        if (avatar != null) {
            Image(
                bitmap = avatar!!,
                contentDescription = "Developer profile image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "AS",
                    color = AboutPrimaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun AboutActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.OpenInNew,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AboutSecondaryText,
            modifier = Modifier.size(22.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                color = AboutPrimaryText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = description,
                color = AboutSecondaryText,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = AboutSecondaryText,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun AboutRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 52.dp, end = 16.dp)
            .height(1.dp)
            .background(AboutBorder)
    )
}

private fun downloadDeveloperAvatar(cacheFile: File): ImageBitmap? = runCatching {
    val request = Request.Builder()
        .url(GITHUB_AVATAR_URL)
        .header("User-Agent", "SciNET-Link")
        .build()

    profileHttpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val bytes = response.body?.bytes() ?: return@use null
        if (bytes.isEmpty() || bytes.size > 2 * 1024 * 1024) return@use null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
        cacheFile.parentFile?.mkdirs()
        val temporaryFile = File(cacheFile.parentFile, "developer-avatar.tmp")
        temporaryFile.writeBytes(bytes)
        if (cacheFile.exists()) cacheFile.delete()
        if (!temporaryFile.renameTo(cacheFile)) {
            temporaryFile.copyTo(cacheFile, overwrite = true)
            temporaryFile.delete()
        }
        bitmap.asImageBitmap()
    }
}.getOrNull()

private fun copyNetworkLogs(context: Context, logs: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SciNET network logs", logs))
    }.onSuccess {
        Toast.makeText(context, "Network logs copied", Toast.LENGTH_SHORT).show()
    }.onFailure {
        Toast.makeText(context, "Could not copy network logs", Toast.LENGTH_SHORT).show()
    }
}

private fun openAboutUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "Could not open the link", Toast.LENGTH_SHORT).show()
    }
}
