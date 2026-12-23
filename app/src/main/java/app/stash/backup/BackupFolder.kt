package app.stash.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A file in the folder the owner picked. [id] is the provider's own name for it. */
data class FolderFile(val id: String, val name: String)

/** The folder the owner picked, wherever it is. Every call may throw an IOException. */
interface BackupFolder {
    /** For the screen: the folder's own name, or null. */
    fun title(): String?
    fun list(): List<FolderFile>
    /** A new, empty file; never an existing one. The provider may change the name. */
    fun create(name: String): FolderFile
    fun openOut(f: FolderFile): OutputStream
    fun openIn(f: FolderFile): InputStream
    fun delete(f: FolderFile): Boolean
}

/** One file the owner chose a place for ("Save a copy as..."). */
interface SaveTarget {
    fun openOut(): OutputStream
    fun delete()
}

/** Providers are other apps and fail in their own ways (a permission that was taken back is a SecurityException). */
private inline fun <T : Any> provider(f: () -> T?): T = try {
    f() ?: throw IOException("the folder gave nothing")
} catch (e: IOException) {
    throw e
} catch (e: Exception) {
    throw IOException("the folder refused", e)
}

/** The Storage Access Framework, called directly (no extra library). */
class SafFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private val dir: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    override fun title(): String? = runCatching {
        resolver.query(dir, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    override fun list(): List<FolderFile> = provider {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(FolderFile(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)).toString(), c.getString(1).orEmpty())) }
        }
    }

    override fun create(name: String): FolderFile = provider {
        DocumentsContract.createDocument(resolver, dir, "application/octet-stream", name)?.let { FolderFile(it.toString(), name) }
    }

    override fun openOut(f: FolderFile): OutputStream = provider { resolver.openOutputStream(Uri.parse(f.id), "w") }
    override fun openIn(f: FolderFile): InputStream = provider { resolver.openInputStream(Uri.parse(f.id)) }
    override fun delete(f: FolderFile): Boolean = provider { DocumentsContract.deleteDocument(resolver, Uri.parse(f.id)) }
}

class SafDocument(private val resolver: ContentResolver, private val uri: Uri) : SaveTarget {
    override fun openOut(): OutputStream = provider { resolver.openOutputStream(uri, "wt") }
    override fun delete() { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
}
