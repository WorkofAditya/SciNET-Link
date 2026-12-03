package com.workofaditya.scinet

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun MeshHelpDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val helpMarkdown = remember(context) {
        context.assets.open("mesh-help.md").bufferedReader().use { it.readText() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mesh Transfer & Mesh Radio") },
        text = { MarkdownPreview(helpMarkdown) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
