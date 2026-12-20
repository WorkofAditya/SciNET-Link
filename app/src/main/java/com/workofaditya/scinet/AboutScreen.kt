package com.workofaditya.scinet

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Policy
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val GITHUB_PROFILE_URL = "https://github.com/WorkofAditya"
private const val GITHUB_AVATAR_URL = "https://avatars.githubusercontent.com/u/167089638?v=4"
private const val ISSUES_URL = "https://github.com/WorkofAditya/SciNET-Link/issues/new"
private const val LICENSE_URL = "https://github.com/WorkofAditya/SciNET-Link/blob/main/LICENSE"
private const val CHANGELOG_RAW_URL = "https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/CHANGELOG.md"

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
    var changelogVisible by remember { mutableStateOf(false) }
    var changelogLoading by remember { mutableStateOf(false) }
    var changelogMarkdown by remember { mutableStateOf<String?>(null) }
    var changelogError by remember { mutableStateOf<String?>(null) }
    var changelogReloadKey by remember { mutableStateOf(0) }
    val sheetMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.74f

    BackHandler(enabled = changelogVisible) {
        changelogVisible = false
    }

    LaunchedEffect(changelogVisible, changelogReloadKey) {
        if (changelogVisible) {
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

    Dialog(
        onDismissRequest = {
            if (changelogVisible) changelogVisible = false else onDismiss()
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
                                color = AboutSecondaryText,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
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
                                        trailingIcon = Icons.Outlined.ChevronRight,
                                        onClick = { changelogVisible = true }
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = changelogVisible,
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(animationSpec = tween(200)),
                    exit = fadeOut(animationSpec = tween(160))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.58f))
                            .clickable { changelogVisible = false }
                    )
                }

                AnimatedVisibility(
                    visible = changelogVisible,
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

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.size(40.dp))
                                Text(
                                    text = "SciNET-Link Changelog",
                                    color = AboutPrimaryText,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { changelogVisible = false }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Close changelog",
                                        tint = AboutSecondaryText
                                    )
                                }
                            }

                            when {
                                changelogLoading -> {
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

                                changelogError != null -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = changelogError.orEmpty(),
                                            color = AboutSecondaryText,
                                            fontSize = 14.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        TextButton(onClick = { changelogReloadKey++ }) {
                                            Text("Retry")
                                        }
                                    }
                                }

                                changelogMarkdown != null -> {
                                    MarkdownPreview(
                                        markdown = changelogMarkdown.orEmpty(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        maxHeight = (sheetMaxHeight - 112.dp).coerceAtLeast(180.dp)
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
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.OpenInNew,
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

private fun openAboutUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "Could not open the link", Toast.LENGTH_SHORT).show()
    }
}
