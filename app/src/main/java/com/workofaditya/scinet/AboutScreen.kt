package com.workofaditya.scinet

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val GITHUB_PROFILE_URL = "https://github.com/WorkofAditya"
private const val GITHUB_AVATAR_URL = "https://avatars.githubusercontent.com/u/167089638?v=4"
private const val ISSUES_URL = "https://github.com/WorkofAditya/SciNET-Link/issues/new"
private const val LICENSE_URL = "https://github.com/WorkofAditya/SciNET-Link/blob/main/LICENSE"
private const val CHANGELOG_URL = "https://github.com/WorkofAditya/SciNET-Link/blob/main/CHANGELOG.md"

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = AboutBackground
        ) {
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
                            text = "v$version",
                            color = AboutSecondaryText,
                            fontSize = 14.sp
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
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                DeveloperAvatar()

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Adityasinh Sodha",
                                        color = AboutPrimaryText,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "@WorkofAditya",
                                        color = AboutSecondaryText,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "github.com/WorkofAditya",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 13.sp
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
                                    icon = Icons.Outlined.BugReport,
                                    title = "Issues / Features",
                                    onClick = { openAboutUrl(context, ISSUES_URL) }
                                )
                                AboutRowDivider()
                                AboutActionRow(
                                    icon = Icons.Outlined.Policy,
                                    title = "License",
                                    onClick = { openAboutUrl(context, LICENSE_URL) }
                                )
                                AboutRowDivider()
                                AboutActionRow(
                                    icon = Icons.Outlined.History,
                                    title = "Changelog",
                                    onClick = { openAboutUrl(context, CHANGELOG_URL) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeveloperAvatar() {
    var avatar by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        avatar = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(GITHUB_AVATAR_URL)
                    .header("User-Agent", "SciNET-Link")
                    .build()

                profileHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    response.body?.byteStream()?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }
            }.getOrNull()
        }
    }

    Surface(
        modifier = Modifier.size(58.dp),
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
                    fontSize = 17.sp,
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
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AboutSecondaryText,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = title,
            color = AboutPrimaryText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Outlined.OpenInNew,
            contentDescription = "Open $title",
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
            .size(width = 1.dp, height = 1.dp)
            .background(AboutBorder)
    )
}

private fun openAboutUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "Could not open the link", Toast.LENGTH_SHORT).show()
    }
}
