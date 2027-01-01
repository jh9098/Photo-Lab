package com.photolab.personal.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class FileScanProgress(val files: Int, val hashed: Int, val hashTotal: Int)

data class FileScanResult(
    val entries: List<FileEntry>,
    val groups: List<FileDupGroup>,
    val errors: Int,
    val truncated: Boolean
)

// DEV15: duplicate regular files with all-files access (MANAGE_EXTERNAL_STORAGE, Download / whole internal
// storage via java.io.File) and the DEV13 SAF folder picker (DocumentsContract) kept as an option.
// No network. Scanning is read-only; deletion is a separate, explicitly confirmed step.
class FileDupScanner(private val context: Context) {

    // API 30+ "All files access" toggle for this app (Settings > Special access > All files access).
    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    // Opens this app's all-files access screen; falls back to the global list screen if the OEM lacks it.
    fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT < 30) return
        val perApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(perApp) }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    // Scans Download or the whole internal storage with plain java.io.File recursion (all-files access).
    suspend fun scanScope(
        scope: FileDupScope,
        checkScope: () -> Boolean = { hasAllFilesAccess() },
        onProgress: suspend (FileScanProgress) -> Unit = {}
    ): FileScanResult = withContext(Dispatchers.IO) {
        val root: File = when (scope) {
            FileDupScope.DOWNLOAD -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            FileDupScope.INTERNAL -> Environment.getExternalStorageDirectory()
            FileDupScope.SAF -> throw IllegalArgumentException("SAF 폴더는 scan(treeUri)를 사용하세요")
        }
        scanRoot(root, scope, checkScope, onProgress)
    }

    // Recursively walks a user-picked SAF folder (ACTION_OPEN_DOCUMENT_TREE) using plain DocumentsContract.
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
                            // System folders (Android/data, .thumbnails, .Trash, ...) are never entered.
                            if (!FileDupCore.isExcludedDirName(name)) dirs.add(docId to "$path$name/")
                        } else if (!name.startsWith(".")) {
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
        finishScan(entries, errors, truncated, checkScope, onProgress)
    }

    private suspend fun scanRoot(
        root: File,
        scope: FileDupScope,
        checkScope: () -> Boolean,
        onProgress: suspend (FileScanProgress) -> Unit
    ): FileScanResult {
        val entries = ArrayList<FileEntry>()
        var errors = 0
        var truncated = false
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath
        val downloadRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        val visitedDirs = HashSet<String>()

        suspend fun walk(dir: File, relative: String, depth: Int) {
            currentCoroutineContext().ensureActive()
            if (!checkScope()) throw SecurityException("파일 접근 권한이 변경되었습니다")
            if (depth > MAX_FILE_DEPTH) {
                truncated = true
                return
            }
            if (!runCatching { dir.exists() }.getOrDefault(false)) {
                if (depth > 0) errors++
                return
            }
            if (!runCatching { dir.isDirectory }.getOrDefault(false)) {
                errors++
                return
            }
            // Canonical-path set stops symlink loops (and bind-mount duplicates) before recursing.
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: return
            if (!visitedDirs.add(canonical)) return
            val children: List<File> = try {
                dir.listFiles()?.sortedBy { it.name.lowercase(Locale.US) } ?: run { errors++; return }
            } catch (e: SecurityException) {
                errors++
                return
            } catch (e: Exception) {
                errors++
                return
            }
            for (child in children) {
                if (entries.size >= MAX_FILE_COUNT) {
                    truncated = true
                    return
                }
                currentCoroutineContext().ensureActive()
                val name = child.name
                // Hidden files/folders (.thumbnails, .Trash, .nomedia, ...) are system caches, never scanned.
                if (name.startsWith(".")) continue
                val childRelative = "$relative$name"
                val isDir = runCatching { child.isDirectory }.getOrDefault(false)
                if (isDir) {
                    if (FileDupCore.isExcludedDirName(name)) continue
                    walk(child, "$childRelative/", depth + 1)
                    if (truncated) return
                } else {
                    if (!runCatching { child.isFile }.getOrDefault(false)) continue
                    val absolute = child.absolutePath
                    if (!FileDupCore.isInScope(scope, absolute, storageRoot, downloadRoot)) continue
                    if (FileDupCore.isExcludedPath(childRelative)) continue
                    val bytes = runCatching { child.length() }.getOrDefault(0L)
                    val modified = runCatching { child.lastModified() }.getOrDefault(0L)
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                    val mime = runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull() ?: ""
                    entries.add(FileEntry(Uri.fromFile(child).toString(), name, relative, bytes, modified, mime))
                    if (entries.size % 25 == 0) onProgress(FileScanProgress(entries.size, 0, 0))
                }
            }
        }

        walk(root, "", 0)
        onProgress(FileScanProgress(entries.size, 0, 0))
        return finishScan(entries, errors, truncated, checkScope, onProgress)
    }

    // Size pre-filter → streaming SHA-256 (ExactCore.digest) for every size candidate.
    private suspend fun finishScan(
        entries: List<FileEntry>,
        errorsIn: Int,
        truncated: Boolean,
        checkScope: () -> Boolean,
        onProgress: suspend (FileScanProgress) -> Unit
    ): FileScanResult {
        val job = currentCoroutineContext()[Job]
        var errors = errorsIn
        val candidates = FileDupCore.sizeCandidates(entries)
        val hashed = ArrayList<Pair<FileEntry, String>>(candidates.size)
        var done = 0
        val check = {
            job?.ensureActive()
            if (!checkScope()) throw SecurityException("파일 접근 권한이 변경되었습니다")
        }
        for (entry in candidates) {
            check()
            val hash: String? = try {
                val filePath = FileDupCore.filePathOf(entry.uri)
                if (filePath != null) {
                    File(filePath).inputStream().use { input -> ExactCore.digest(input, entry.bytes) { check() } }
                } else {
                    context.contentResolver.openInputStream(Uri.parse(entry.uri))?.use { input ->
                        ExactCore.digest(input, entry.bytes) { check() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                if (!checkScope()) throw SecurityException("파일 접근 권한이 변경되었습니다")
                errors++
                null
            } catch (e: Exception) {
                errors++
                null
            }
            if (hash != null) hashed.add(entry to hash)
            done++
            onProgress(FileScanProgress(entries.size, done, candidates.size))
        }
        val groups = FileDupCore.groups(hashed)
        return FileScanResult(entries, groups, errors, truncated)
    }

    // Deletes one file the user explicitly confirmed (no trash: immediate and permanent).
    // file:// entries (all-files scan) use File.delete(); content:// entries (SAF) use DocumentsContract.
    suspend fun delete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (uri.scheme == "file") {
                val path = uri.path
                !path.isNullOrEmpty() && File(path).delete()
            } else {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }
        }.getOrDefault(false)
    }

    companion object {
        // SAF tree walk limits (DEV13)
        const val MAX_DEPTH = 8
        const val MAX_FILES = 50_000
        // All-files java.io.File walk limits (DEV15)
        const val MAX_FILE_DEPTH = 16
        const val MAX_FILE_COUNT = 100_000
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
}
