package com.workofaditya.scinet

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object FolderArchive {
    private data class ArchiveEntry(
        val document: DocumentFile,
        val path: String,
        val isDirectory: Boolean,
        val sizeBytes: Long = 0L
    )

    fun folderName(context: Context, treeUri: Uri): String =
        safeName(DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Folder")

    /** Creates a ZIP from a SAF tree URI without taking ownership of the source. */
    fun create(
        context: Context,
        treeUri: Uri,
        onProgress: (processedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Uri {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalArgumentException("The selected folder is unavailable")
        if (!root.isDirectory || !root.canRead()) {
            throw IllegalArgumentException("SciNET cannot read this folder")
        }

        val rootName = safeName(root.name ?: "Folder")
        val entries = mutableListOf<ArchiveEntry>()
        var totalBytes = 0L
        root.listFiles().forEach { child ->
            totalBytes += collectEntries(context, child, "$rootName/", entries)
        }

        // The scan phase has no reliable denominator yet. Once it completes, report
        // the provider-reported source-byte total before writing the ZIP; actual reads
        // correct any size discrepancies as each file is processed.
        onProgress(0L, totalBytes)

        val directory = File(context.filesDir, "folder-shares").apply { mkdirs() }
        val archive = File(
            directory,
            "${rootName}-${System.currentTimeMillis()}.zip"
        )

        try {
            var processedBytes = 0L
            var actualTotalBytes = totalBytes
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                entries.forEach { entry ->
                    if (entry.isDirectory) {
                        zip.putNextEntry(ZipEntry(entry.path))
                        zip.closeEntry()
                    } else {
                        zip.putNextEntry(ZipEntry(entry.path))
                        var fileProcessedBytes = 0L
                        context.contentResolver.openInputStream(entry.document.uri)?.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                zip.write(buffer, 0, read)
                                processedBytes += read
                                fileProcessedBytes += read
                                onProgress(processedBytes, actualTotalBytes)
                            }
                        } ?: throw IllegalStateException(
                            "Could not read ${entry.document.name ?: "file"}"
                        )
                        zip.closeEntry()

                        // Correct provider-reported sizes against the bytes actually read.
                        if (fileProcessedBytes != entry.sizeBytes) {
                            actualTotalBytes = (
                                actualTotalBytes - entry.sizeBytes + fileProcessedBytes
                            ).coerceAtLeast(processedBytes)
                            onProgress(processedBytes, actualTotalBytes)
                        }
                    }
                }
            }

            if (!archive.isFile || archive.length() == 0L) {
                throw IllegalStateException("The selected folder is empty or could not be archived")
            }

            onProgress(processedBytes, actualTotalBytes)
            return FileProvider.getUriForFile(
                context,
                context.packageName + ".files",
                archive
            )
        } catch (error: Exception) {
            archive.delete()
            throw error
        }
    }

    private fun collectEntries(
        context: Context,
        document: DocumentFile,
        parentPath: String,
        entries: MutableList<ArchiveEntry>
    ): Long {
        val name = safeName(document.name ?: "item")
        val path = parentPath + name
        if (document.isDirectory) {
            val directoryPath = "$path/"
            entries += ArchiveEntry(document, directoryPath, isDirectory = true)
            var sizeBytes = 0L
            document.listFiles().forEach { child ->
                sizeBytes += collectEntries(context, child, directoryPath, entries)
            }
            return sizeBytes
        }

        val sizeBytes = measureSize(context, document)
        entries += ArchiveEntry(document, path, isDirectory = false, sizeBytes = sizeBytes)
        return sizeBytes
    }

    /**
     * Prefer provider metadata. For empty/unknown lengths, measure the stream so that
     * providers which omit SIZE still produce a truthful progress denominator.
     */
    private fun measureSize(context: Context, document: DocumentFile): Long {
        val documentLength = document.length()
        if (documentLength > 0L) return documentLength

        val descriptorLength = runCatching {
            context.contentResolver.openAssetFileDescriptor(document.uri, "r")
                ?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
        if (descriptorLength > 0L) return descriptorLength

        val input = context.contentResolver.openInputStream(document.uri)
            ?: throw IllegalStateException("Could not read ${document.name ?: "file"}")
        return input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            var measuredBytes = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read > 0) measuredBytes += read
            }
            measuredBytes
        }
    }

    private fun safeName(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "_")
            .trim()
            .take(120)
            .ifBlank { "Folder" }
}
