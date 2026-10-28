package com.shellrs.android.files

import com.shellrs.android.hosts.title
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.Host
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/**
 * Where files go on this device: what the user downloads, a folder for each host that the
 * system's Files app shows too, and the copies made of what is picked to upload.
 */
class FileFolders(val downloads: File, val uploads: File) {
    /** The folder in 已下载的文件 for what comes down from [host]. */
    fun downloads(host: Host): File = File(downloads, LocalFiles.folderName(host.title))

    /** A new folder for the copies of one upload. */
    fun staging(): File = File(uploads, UUID.randomUUID().toString())

    /** Clears what an earlier run left: its queue went with it. */
    fun clearLeftovers() {
        uploads.deleteRecursively()
    }
}

/** A file or folder on this device, in 已下载的文件. */
data class LocalItem(val file: File, val isFolder: Boolean, val size: Long, val modified: Long) {
    val name: String
        get() = file.name
}

/** A file the user picked to upload: its name, and how to read it while it can still be read. */
class PickedFile(val name: String, val open: () -> InputStream)

object LocalFiles {
    /**
     * [title] as a folder's name: what a name cannot hold, or a file manager shows otherwise,
     * made 「-」, and no leading dot to hide it.
     */
    fun folderName(title: String): String {
        val name = title.map { if (it == '/' || it == ':') '-' else it }.joinToString("")
            .trim()
            .trimStart('.')
        return name.ifEmpty { "Host" }
    }

    /**
     * Whether [copy] is a file the same as [entry] on the server: its size, and its time to the
     * second, which a download gives it. A server that gives no time leaves it unknown, so not
     * the same.
     */
    fun same(copy: File, entry: DirectoryEntry): Boolean {
        val modified = entry.modified ?: return false
        return copy.isFile && copy.length().toULong() == entry.size && copy.lastModified() / 1000 == modified.toLong()
    }

    /**
     * Copies [picked], which may be outside the app and out of reach later, each into a folder
     * of its own under [staging], so two of the same name both go.
     */
    fun copy(picked: List<PickedFile>, staging: File): List<File> = picked.mapIndexed { index, file ->
        val folder = File(staging, index.toString())
        if (!folder.mkdirs()) {
            throw IOException(folder.path)
        }
        val copy = File(folder, safeName(file.name))
        file.open().use { input -> copy.outputStream().use { input.copyTo(it) } }
        copy
    }

    /** What [folder] holds, folders first, without the hidden ones or the partial files of downloads under way. */
    fun list(folder: File): List<LocalItem> = folder.listFiles().orEmpty()
        .filter { !it.name.startsWith(".") && it.extension != "filepart" }
        .map { LocalItem(it, it.isDirectory, it.length(), it.lastModified()) }
        .sortedWith(compareBy<LocalItem> { !it.isFolder }.thenBy(NaturalOrder) { it.name })

    /** Deletes [file], a folder with all in it, saying what stopped it. */
    @OptIn(ExperimentalPathApi::class)
    fun delete(file: File) {
        file.toPath().deleteRecursively()
    }

    /** A name another app gave, as one file's name here: no folders in it, and not 「.」 or 「..」. */
    private fun safeName(name: String): String {
        val last = name.substringAfterLast('/')
        return if (last.isEmpty() || last == "." || last == "..") "file" else last
    }
}
