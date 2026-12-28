package com.nooralhakami.docreader.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream

data class SafDocumentMeta(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val format: DocumentFormat,
    val folderUri: String? = null,
)

/**
 * Safe Storage Access Framework helper.
 * Reads metadata and scans linked folders in place — never copies user files unless
 * streaming a seekable cache copy is strictly required by `PdfRenderer` / `RandomAccessFile`
 * for transient `content://` URIs from external apps (WhatsApp, Gmail, etc.).
 */
class SafDocumentHelper(private val context: Context) {

    fun tryTakePersistablePermission(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            // Transient URIs (e.g., WhatsApp/Gmail share intents) don't support persistable grants
        }
    }

    fun inspectUri(uri: Uri, hintMimeType: String? = null): SafDocumentMeta? {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L

        if (uri.scheme == "content") {
            try {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
            } catch (_: Exception) {
                // Fall through to path parsing
            }
        } else if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.exists()) {
                name = f.name
                size = f.length()
            }
        }

        val resolvedName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document"
        val resolvedMime = hintMimeType ?: try {
            resolver.getType(uri)
        } catch (_: Exception) {
            null
        }
        val format = DocumentFormat.fromMimeOrName(resolvedMime, resolvedName) ?: return null
        return SafDocumentMeta(
            uri = uri,
            displayName = resolvedName,
            sizeBytes = size.coerceAtLeast(0L),
            format = format,
        )
    }

    fun scanFolder(treeUri: Uri, maxDepth: Int = 2, maxFiles: Int = 250): List<SafDocumentMeta> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val found = ArrayList<SafDocumentMeta>()

        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > maxDepth || found.size >= maxFiles) return
            val children = try {
                dir.listFiles()
            } catch (_: Exception) {
                return
            }
            for (child in children) {
                if (found.size >= maxFiles) break
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    val fmt = DocumentFormat.fromMimeOrName(child.type, name) ?: continue
                    found.add(
                        SafDocumentMeta(
                            uri = child.uri,
                            displayName = name,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            format = fmt,
                            folderUri = treeUri.toString(),
                        )
                    )
                }
            }
        }

        walk(root, 0)
        return found
    }

    fun getFolderDisplayName(treeUri: Uri): String {
        return DocumentFile.fromTreeUri(context, treeUri)?.name
            ?: treeUri.lastPathSegment?.substringAfterLast(':')
            ?: treeUri.toString()
    }

    /**
     * Copies a URI stream into a bounded app-private temp file strictly for seek-based
     * parsing (e.g. `ChunkedTextIndex` on a 20 MB `content://` stream). Caller owns cleanup
     * via the cache directory eviction policy.
     */
    fun openSeekableTempFile(uri: Uri, suffix: String): File {
        if (uri.scheme == "file") {
            val local = uri.path?.let { File(it) }
            if (local != null && local.exists() && local.canRead()) {
                return local
            }
        }
        val tempDir = File(context.cacheDir, "reader_stream").apply { mkdirs() }
        pruneCacheDir(tempDir, maxBytes = 64L * 1024L * 1024L)
        val key = uri.toString().hashCode().toUInt().toString(16)
        val target = File(tempDir, "doc_$key.$suffix")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw SecurityException("Cannot open input stream for $uri")
        input.use { src ->
            FileOutputStream(target).use { dst ->
                src.copyTo(dst, bufferSize = 64 * 1024)
            }
        }
        return target
    }

    private fun pruneCacheDir(dir: File, maxBytes: Long) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }
}
