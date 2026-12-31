package com.photolab.personal.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class FileScanProgress(val files: Int, val hashed: Int, val hashTotal: Int)

data class FileScanResult(
    val entries: List<FileEntry>,
    val groups: List<FileDupGroup>,
    val errors: Int,
    val truncated: Boolean
)

// Recursively walks a user-picked SAF folder (ACTION_OPEN_DOCUMENT_TREE) using plain DocumentsContract.
// No extra storage permission, no network. Scanning is read-only; deletion is a separate confirmed step.
class FileDupScanner(private val context: Context) {

    suspend fun scan(
        treeUri: Uri,
        checkScope: () -> Boolean = { true },
        onProgress: suspend (FileScanProgress) -> Unit = {}
    ): FileScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val entries = ArrayList<FileEntry>()
        var errors = 0
        var truncated = false
        val job = currentCoroutineContext()[Job]

        suspend fun walk(parentId: String, path: String, depth: Int) {
            currentCoroutineContext().ensureActive()
            if (!checkScope()) throw SecurityException("폴더 접근 범위 변경")
            if (depth > MAX_DEPTH) {
                truncated = true
                return
            }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val dirs = ArrayList<Pair<String, String>>()
            try {
                val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
                if (cursor == null) {
                    errors++
                    return
                }
                cursor.use { c ->
                    while (c.moveToNext()) {
                        if (entries.size >= MAX_FILES) {
                            truncated = true
                            break
                        }
                        val docId = c.getString(0) ?: continue
                        val name = c.getString(1) ?: ""
                        val mime = c.getString(2) ?: ""
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        val modified = if (c.isNull(4)) 0L else c.getLong(4)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            dirs.add(docId to "$path$name/")
                        } else {
                            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            entries.add(FileEntry(uri.toString(), name, path, size, modified, mime))
                            if (entries.size % 25 == 0) onProgress(FileScanProgress(entries.size, 0, 0))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors++
                return
            }
            if (truncated) return
            for ((id, childPath) in dirs) walk(id, childPath, depth + 1)
        }

        walk(rootId, "", 0)
        onProgress(FileScanProgress(entries.size, 0, 0))

        val candidates = FileDupCore.sizeCandidates(entries)
        val hashed = ArrayList<Pair<FileEntry, String>>(candidates.size)
        var done = 0
        for (entry in candidates) {
            job?.ensureActive()
            if (!checkScope()) throw SecurityException("폴더 접근 범위 변경")
            val uri = runCatching { Uri.parse(entry.uri) }.getOrNull()
            val hash: String? = if (uri == null) {
                errors++
                null
            } else {
                try {
                    resolver.openInputStream(uri)?.use { input ->
                        // Reuses the exact-duplicate SHA-256 streaming digest.
                        ExactCore.digest(input, entry.bytes) {
                            job?.ensureActive()
                            if (!checkScope()) throw SecurityException("폴더 접근 범위 변경")
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    if (!checkScope()) throw e
                    errors++
                    null
                } catch (e: Exception) {
                    errors++
                    null
                }
            }
            if (hash != null) hashed.add(entry to hash)
            done++
            onProgress(FileScanProgress(entries.size, done, candidates.size))
        }

        val groups = FileDupCore.groups(hashed)
        FileScanResult(entries, groups, errors, truncated)
    }

    // Deletes one document the user explicitly confirmed (SAF has no trash: this is immediate and permanent).
    suspend fun delete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)
    }

    companion object {
        const val MAX_DEPTH = 8
        const val MAX_FILES = 50_000
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
}
