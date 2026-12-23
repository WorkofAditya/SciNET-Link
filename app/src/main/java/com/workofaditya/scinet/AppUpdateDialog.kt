package com.workofaditya.scinet

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

private val releaseNotesParser = Parser.builder().build()
private val releaseNotesRenderer = HtmlRenderer.builder()
    .escapeHtml(true)
    .build()

private fun renderMarkdownHtml(
    markdown: String,
    bodyTextColor: String,
    linkTextColor: String,
    underlineLinks: Boolean
): String {
    val strongTextColor = if (bodyTextColor == "#FFFFFF") "#FFFFFF" else "#E8EEF4"
    val quoteTextColor = if (bodyTextColor == "#FFFFFF") "#FFFFFF" else "#9BAAB7"
    val codeTextColor = if (bodyTextColor == "#FFFFFF") "#FFFFFF" else "#E8EEF4"
    val linkTextDecoration = if (underlineLinks) "underline" else "none"
    val content = releaseNotesRenderer.render(
        releaseNotesParser.parse(markdown.ifBlank { "No release notes were provided." })
    )
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <style>
            body { font-family: sans-serif; font-size: 15px; line-height: 1.58; color: $bodyTextColor; margin: 0; padding: 0 1px 24px; overflow-wrap: anywhere; background: transparent; }
            h1, h2, h3, h4 { color: #F0F4F8; font-weight: 600; line-height: 1.3; margin: 22px 0 10px; }
            h1 { font-size: 1.42em; } h2 { font-size: 1.22em; } h3 { font-size: 1.08em; }
            p { margin: 8px 0 12px; }
            ul, ol { padding-left: 22px; margin: 8px 0 16px; }
            li { margin: 7px 0; padding-left: 2px; }
            strong { color: $strongTextColor; font-weight: 600; }
            pre, code { background: #17212C; color: $codeTextColor; border-radius: 5px; }
            code { padding: 2px 5px; }
            pre { padding: 12px; white-space: pre-wrap; }
            blockquote { margin: 12px 0; padding-left: 12px; border-left: 2px solid #536578; color: $quoteTextColor; }
            a { color: $linkTextColor; text-decoration: $linkTextDecoration; }
            hr { border: 0; border-top: 1px solid #293644; margin: 18px 0; }
            img { max-width: 100%; }
          </style>
        </head>
        <body>$content</body>
        </html>
    """.trimIndent()
}

@Composable
internal fun MarkdownPreview(
    markdown: String,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 320.dp,
    bodyTextColor: String = "#B1BECA",
    linkTextColor: String = "#91A1FF",
    underlineLinks: Boolean = false
) {
    val markdownHtml = renderMarkdownHtml(
        markdown = markdown,
        bodyTextColor = bodyTextColor,
        linkTextColor = linkTextColor,
        underlineLinks = underlineLinks
    )

    AndroidView(
        modifier = modifier
            .padding(top = 12.dp)
            .heightIn(min = 120.dp, max = maxHeight),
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
        update = {
            it.loadDataWithBaseURL(null, markdownHtml, "text/html", "UTF-8", null)
        }
    )
}

@Composable
internal fun AppUpdateDialog(
    update: AppUpdateInfo,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("New update v${update.version}")
        },
        text = {
            MarkdownPreview(update.releaseNotes)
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
