package com.workofaditya.scinet

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

private val releaseNotesParser = Parser.builder().build()
private val releaseNotesRenderer = HtmlRenderer.builder()
    .escapeHtml(true)
    .build()

private fun renderReleaseNotes(markdown: String): String {
    val content = releaseNotesRenderer.render(
        releaseNotesParser.parse(markdown.ifBlank { "No release notes were provided." })
    )
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <style>
            body { font-family: sans-serif; font-size: 14px; line-height: 1.5; color: #202124; margin: 0; padding: 0 2px 8px; overflow-wrap: anywhere; }
            h1, h2, h3, h4 { line-height: 1.25; margin: 16px 0 8px; }
            h1 { font-size: 1.45em; } h2 { font-size: 1.3em; } h3 { font-size: 1.15em; }
            p { margin: 8px 0; }
            ul, ol { padding-left: 22px; margin: 8px 0; }
            li { margin: 4px 0; }
            pre, code { background: #eeeeee; border-radius: 4px; }
            code { padding: 2px 4px; }
            pre { padding: 10px; white-space: pre-wrap; }
            blockquote { margin: 8px 0; padding-left: 12px; border-left: 3px solid #9e9e9e; color: #555; }
            a { color: #1565c0; }
            hr { border: 0; border-top: 1px solid #cccccc; }
            img { max-width: 100%; }
          </style>
        </head>
        <body>$content</body>
        </html>
    """.trimIndent()
}

@Composable
internal fun AppUpdateDialog(
    update: AppUpdateInfo,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit
) {
    val releaseNotesHtml = renderReleaseNotes(update.releaseNotes)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("New update v${update.version}")
        },
        text = {
            Column {
                Text(
                    text = "Version ${update.version}",
                    style = MaterialTheme.typography.labelLarge
                )
                AndroidView(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .heightIn(min = 120.dp, max = 320.dp),
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.javaScriptEnabled = false
                            settings.domStorageEnabled = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url ?: return true
                                    if (url.scheme == "https" || url.scheme == "http") {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, url))
                                        }
                                    }
                                    return true
                                }
                            }
                        }
                    },
                    update = { it.loadDataWithBaseURL(null, releaseNotesHtml, "text/html", "UTF-8", null) }
                )
            }
        },
        confirmButton = {
            Button(onClick = onUpdate) {
                Text("Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Later")
            }
        }
    )
}
