package dev.kaiterm.kaiterm.ui

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import java.io.InputStream
import java.io.OutputStream

data class LocalFileEntry(
    val name: String,
    val uri: Uri,
    val directory: Boolean,
    val size: Long,
    val modifiedSeconds: Long
)

data class LocalFolder(val name: String, val uri: Uri)

/**
 * Wraps Storage Access Framework access to a user-picked folder tree. Uses [DocumentsContract]
 * directly rather than the androidx DocumentFile wrapper, since DocumentFile.listFiles() issues
 * one query per child while DocumentsContract lists a whole directory in a single query.
 *
 * [LocalFolder.uri] is always a document URI built via [DocumentsContract.buildDocumentUriUsingTree],
 * which carries the originating tree id, so it can be passed back in as the "tree" argument for
 * further child queries without separately tracking the raw tree URI.
 */
class LocalFileSession(private val context: Context) {
    private val preferences = context.getSharedPreferences("kaiterm_local_tree", Context.MODE_PRIVATE)
    private val resolver: ContentResolver get() = context.contentResolver

    fun savedRoot(): LocalFolder? {
        val treeUri = preferences.getString(KEY_TREE_URI, null)?.let(Uri::parse) ?: return null
        val stillGranted = resolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission && it.isWritePermission }
        if (!stillGranted) {
            preferences.edit().remove(KEY_TREE_URI).apply()
            return null
        }
        return rootFolder(treeUri)
    }

    fun selectTree(treeUri: Uri): LocalFolder {
        resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        preferences.edit().putString(KEY_TREE_URI, treeUri.toString()).apply()
        return rootFolder(treeUri)
    }

    fun forget() {
        preferences.edit().remove(KEY_TREE_URI).apply()
    }

    fun list(folder: LocalFolder): Result<List<LocalFileEntry>> = runCatching {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folder.uri, DocumentsContract.getDocumentId(folder.uri))
        val entries = mutableListOf<LocalFileEntry>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                val childUri = DocumentsContract.buildDocumentUriUsingTree(folder.uri, cursor.getString(0))
                entries += LocalFileEntry(
                    name = name,
                    uri = childUri,
                    directory = cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = cursor.getLong(3),
                    modifiedSeconds = cursor.getLong(4) / 1000
                )
            }
        }
        entries.sortedWith(compareByDescending<LocalFileEntry> { it.directory }.thenBy { it.name.lowercase() })
    }

    fun createDirectory(parent: LocalFolder, name: String): Result<Unit> = runCatching {
        DocumentsContract.createDocument(resolver, parent.uri, DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: error("Could not create the folder.")
    }

    /** Creates a new empty file under [parent] ready to be opened for writing (e.g. for a download). */
    fun createFile(parent: LocalFolder, name: String): Result<Uri> = runCatching {
        val extension = name.substringAfterLast('.', "")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        DocumentsContract.createDocument(resolver, parent.uri, mime, name) ?: error("Could not create $name.")
    }

    fun delete(entry: LocalFileEntry): Result<Unit> = delete(entry.uri, entry.name)

    fun delete(uri: Uri, name: String): Result<Unit> = runCatching {
        if (!DocumentsContract.deleteDocument(resolver, uri)) error("Could not delete $name.")
    }

    fun openInput(uri: Uri): InputStream = resolver.openInputStream(uri) ?: error("Could not open the local file for reading.")

    /** "wt" (write + truncate) rather than the default "w" mode, which some providers don't truncate. */
    fun openOutput(uri: Uri): OutputStream = resolver.openOutputStream(uri, "wt") ?: error("Could not open the local file for writing.")

    private fun rootFolder(treeUri: Uri): LocalFolder {
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        return LocalFolder(queryDisplayName(rootUri) ?: "Local", rootUri)
    }

    private fun queryDisplayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    companion object {
        private const val KEY_TREE_URI = "tree_uri"
    }
}
