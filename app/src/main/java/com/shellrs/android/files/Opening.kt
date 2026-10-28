package com.shellrs.android.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QuestionMark
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.FileProvider
import com.shellrs.android.R
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.EntryKind
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** How a file on this device is looked at: here, as a picture or as text, or in another app. */
enum class Viewing { IMAGE, TEXT, ELSEWHERE }

/** Files on this device handed to the screens here and to other apps. */
object Opening {
    private const val UNKNOWN = "application/octet-stream"

    /** From this size text goes to another app: a viewer for logs that size does it better. */
    const val TEXT_LIMIT = 1 shl 20

    /** What the user downloaded, as other apps are given it: [FileProvider]'s authority. */
    fun uri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun mimeType(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: if (isText(name)) "text/plain" else UNKNOWN

    /** How [file] is looked at: read on a background thread, as it reads the file. */
    fun viewing(file: File): Viewing {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            return Viewing.IMAGE
        }
        return if (readText(file) != null) Viewing.TEXT else Viewing.ELSEWHERE
    }

    /** [file] as text, if it is UTF-8 without NULs and small enough to show here. */
    fun readText(file: File): String? {
        if (file.length() > TEXT_LIMIT) {
            return null
        }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            return null
        }
        return text.takeIf { '\u0000' !in it }
    }

    /**
     * Opens [file] in the app the system has for its kind. Whether there was one. A kind not known
     * goes to none: what takes any bytes, such as Google Wallet's import of passes, opens and
     * closes at once.
     */
    fun openElsewhere(context: Context, file: File): Boolean {
        val type = mimeType(file.name)
        if (type == UNKNOWN) {
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(context, file), type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** The system's share sheet for [file]. */
    fun share(context: Context, file: File) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType(file.name))
            .putExtra(Intent.EXTRA_STREAM, uri(context, file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.downloads_share)))
    }

    /** Names the system knows no kind for that are text all the same: scripts, configuration, logs. */
    private fun isText(name: String): Boolean {
        val lower = name.lowercase()
        return lower.substringAfterLast('.', "") in TEXT_SUFFIXES || lower in TEXT_NAMES
    }

    private val TEXT_SUFFIXES = setOf(
        "txt", "log", "md", "conf", "cfg", "ini", "toml", "yml", "yaml", "json", "xml", "csv", "env",
        "sh", "bash", "zsh", "py", "rb", "pl", "js", "ts", "go", "rs", "c", "h", "cpp", "java", "kt",
        "sql", "service", "properties",
    )

    private val TEXT_NAMES = setOf("dockerfile", "makefile", "readme", "license", "hosts", "authorized_keys")

    /** The icon for a file named [name], by its kind. */
    fun icon(name: String): ImageVector {
        val type = mimeType(name)
        return when {
            type.startsWith("image/") -> Icons.Outlined.Image
            type.startsWith("audio/") -> Icons.Outlined.MusicNote
            type.startsWith("video/") -> Icons.Outlined.Movie
            type == "application/pdf" -> Icons.Outlined.PictureAsPdf
            type.startsWith("text/") || type == "application/json" || type == "application/xml" -> Icons.Outlined.Description
            type in ARCHIVES -> Icons.Outlined.FolderZip
            else -> Icons.AutoMirrored.Outlined.InsertDriveFile
        }
    }

    private val ARCHIVES = setOf(
        "application/zip", "application/gzip", "application/x-gzip", "application/x-tar",
        "application/x-bzip2", "application/x-xz", "application/x-7z-compressed", "application/x-rar-compressed",
        "application/java-archive", "application/vnd.android.package-archive",
    )
}

/** Its icon in a list: a folder, a link to one, a file by its kind, or what is neither. */
val DirectoryEntry.icon: ImageVector
    get() = when {
        isFolder -> if (kind == EntryKind.SYMLINK) Icons.Outlined.Folder else Icons.Filled.Folder
        !isFile -> if (kind == EntryKind.SYMLINK) Icons.Outlined.Link else Icons.Outlined.QuestionMark
        else -> Opening.icon(name)
    }
