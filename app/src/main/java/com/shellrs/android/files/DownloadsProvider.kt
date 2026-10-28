package com.shellrs.android.files

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import androidx.core.net.toUri
import com.shellrs.android.R
import com.shellrs.android.app.LocalFolders
import java.io.File
import java.io.FileNotFoundException

/**
 * 已下载的文件 in the system's Files app, as iOS's Files app shows an app's documents: each host's
 * folder, laid out as on the server, to open, share or delete. Nothing is written through it:
 * what is there comes from the servers.
 */
class DownloadsProvider : DocumentsProvider() {
    private val base: File
        get() = LocalFolders.files(context!!).downloads

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val context = context!!
        val cursor = MatrixCursor(projection ?: ROOT_COLUMNS)
        cursor.newRow()
            .add(Root.COLUMN_ROOT_ID, ROOT)
            .add(Root.COLUMN_DOCUMENT_ID, ROOT)
            .add(Root.COLUMN_TITLE, "ShellRS")
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_SUMMARY, context.getString(R.string.downloads_provider_summary))
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD)
        cursor.setNotificationUri(context.contentResolver, base(context))
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: DOCUMENT_COLUMNS)
        include(cursor, documentId, file(documentId))
        cursor.setNotificationUri(context!!.contentResolver, base(context!!))
        return cursor
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(projection ?: DOCUMENT_COLUMNS)
        for (item in LocalFiles.list(file(parentDocumentId))) {
            include(cursor, id(item.file), item.file)
        }
        cursor.setNotificationUri(context!!.contentResolver, base(context!!))
        return cursor
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") {
            throw UnsupportedOperationException("read only")
        }
        val file = file(documentId)
        if (!file.isFile) {
            throw FileNotFoundException(documentId)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun deleteDocument(documentId: String) {
        if (documentId == ROOT) {
            throw UnsupportedOperationException("the root stays")
        }
        LocalFiles.delete(file(documentId))
        changed(context!!)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        documentId.startsWith(if (parentDocumentId == ROOT) "$ROOT:" else "$parentDocumentId/")

    override fun getDocumentType(documentId: String): String {
        val file = file(documentId)
        return if (file.isDirectory) Document.MIME_TYPE_DIR else Opening.mimeType(file.name)
    }

    private fun include(cursor: MatrixCursor, documentId: String, file: File) {
        val folder = documentId == ROOT || file.isDirectory
        cursor.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, documentId)
            .add(Document.COLUMN_DISPLAY_NAME, if (documentId == ROOT) "ShellRS" else file.name)
            .add(Document.COLUMN_MIME_TYPE, if (folder) Document.MIME_TYPE_DIR else Opening.mimeType(file.name))
            .add(Document.COLUMN_SIZE, if (folder) null else file.length())
            .add(Document.COLUMN_LAST_MODIFIED, file.lastModified().takeIf { it > 0 })
            .add(Document.COLUMN_FLAGS, if (documentId == ROOT) 0 else Document.FLAG_SUPPORTS_DELETE)
    }

    /** `root`, or `root:` and the path under it. */
    private fun id(file: File): String {
        val relative = file.relativeTo(base.canonicalFile).path
        return if (relative.isEmpty()) ROOT else "$ROOT:$relative"
    }

    /** The file [documentId] is, which has to be under 已下载的文件: an id made up to reach outside it is not found. */
    private fun file(documentId: String): File {
        val base = base.canonicalFile
        if (documentId == ROOT) {
            base.mkdirs()
            return base
        }
        val relative = documentId.removePrefix("$ROOT:").takeIf { it != documentId } ?: throw FileNotFoundException(documentId)
        val file = File(base, relative).canonicalFile
        if (!file.path.startsWith(base.path + File.separator) || !file.exists()) {
            throw FileNotFoundException(documentId)
        }
        return file
    }

    companion object {
        private const val ROOT = "root"

        private val ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
        )

        private val DOCUMENT_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )

        /** Every list this provider gave, which the Files app reads again when told. */
        private fun base(context: Context): Uri = "content://${context.packageName}.downloads/".toUri()

        /** Tells the Files app what it shows changed: a download finished or a file was deleted. */
        fun changed(context: Context) {
            context.contentResolver.notifyChange(base(context), null)
        }
    }
}
