package com.workofaditya.scinet

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object FolderArchive {
    /** Creates a ZIP from a SAF tree URI without taking ownership of the source. */
    fun create(context: Context, treeUri: Uri): Uri {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalArgumentException("The selected folder is unavailable")
        if (!root.isDirectory || !root.canRead()) {
            throw IllegalArgumentException("SciNET cannot read this folder")
        }

        val directory = File(context.filesDir, "folder-shares").apply { mkdirs() }
        val archive = File(
            directory,
            "\${safeName(root.name ?: "Folder")}-\${System.currentTimeMillis()}.zip"
        )
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            val rootName = safeName(root.name ?: "Folder")
            root.listFiles().forEach { child ->
                addToArchive(context, child, "$rootName/", zip)
            }
        }

        if (!archive.isFile || archive.length() == 0L) {
            archive.delete()
            throw IllegalStateException("The selected folder is empty or could not be archived")
        }

        return FileProvider.getUriForFile(context, context.packageName + ".files", archive)
    }

    private fun addToArchive(
        context: Context,
        document: DocumentFile,
        parentPath: String,
        zip: ZipOutputStream
    ) {
        val name = safeName(document.name ?: "item")
        val path = parentPath + name
        if (document.isDirectory) {
            val directoryPath = "$path/"
            zip.putNextEntry(ZipEntry(directoryPath))
            zip.closeEntry()
            document.listFiles().forEach { child ->
                addToArchive(context, child, directoryPath, zip)
            }
            return
        }

        zip.putNextEntry(ZipEntry(path))
        context.contentResolver.openInputStream(document.uri)?.use { input ->
            input.copyTo(zip, bufferSize = 64 * 1024)
        } ?: throw IllegalStateException("Could not read $name")
        zip.closeEntry()
    }

    private fun safeName(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\\\u0000-\\\\u001F]"), "_")
            .trim()
            .take(120)
            .ifBlank { "Folder" }
}
