package com.shellrs.android.files

import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.design.Lucide
import com.shellrs.android.waitUntil
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.EntryKind
import com.shellrs.core.SshException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class FilesModelTest {
    private val test = TestCore()
    private val downloads = File(test.files.downloads, "Host")

    @After
    fun tearDown() = test.close()

    private fun model() = FilesModel(downloads, test.files, test.scope) { throw SshException.NotConnected() }

    private fun entry(size: ULong = 5u, modified: UInt? = 1_700_000_000u) = DirectoryEntry(
        name = "notes.txt", kind = EntryKind.FILE, size = size, modified = modified, permissions = 420u,
        owner = null, group = null, targetKind = null,
    )

    /** With the terminal not connected, the files say so, and what was asked for waits in the queue for the next session. */
    @Test
    fun withoutAConnectionItSaysWhyAndKeepsTheQueue() = TestMain.run {
        val files = model()
        files.download(listOf("/etc/hosts"))
        waitUntil("opening fails") { (files.state as? FilesModel.State.Disconnected)?.reason != null }
        assertEquals(FilesModel.State.Disconnected("终端未连接，重新连接终端后才能浏览文件"), files.state)
        assertEquals(listOf(TransferEntry.State.PENDING), files.queue.entries.map { it.state })
        try {
            files.list("/")
            fail("listed without a session")
        } catch (e: SshException.NotConnected) {
            // As it should.
        }
    }

    /**
     * The copy in 已下载的文件 is the same as the server's file when it is where that file is on
     * the server, of its size and time: previewed at once, while a different one is brought down
     * there; one of the name in another folder is another file. A preview given up leaves what is
     * there alone.
     */
    @Test
    fun aCopyHereTheSameIsShownAtOnce() = TestMain.run {
        val srv = File(downloads, "srv").apply { mkdirs() }
        val copy = File(srv, "notes.txt")
        copy.writeText("hello")
        copy.setLastModified(1_700_000_000_000)
        val files = model()

        assertEquals(copy.path, files.downloaded("/srv/notes.txt", entry())?.path)
        assertNull(files.preview("/srv/notes.txt", entry()))
        assertEquals(copy.path, files.preview?.path)
        assertTrue(files.queue.entries.isEmpty())
        files.preview = null

        // Elsewhere on the server, changed there, or no time to tell by: not the same.
        assertNull(files.downloaded("/srv/b/notes.txt", entry()))
        assertNull(files.downloaded("/notes.txt", entry()))
        assertNull(files.downloaded("/srv/notes.txt", entry(size = 6u)))
        assertNull(files.downloaded("/srv/notes.txt", entry(modified = 1_700_000_001u)))
        assertNull(files.downloaded("/srv/notes.txt", entry(modified = null)))

        val job = files.preview("/srv/notes.txt", entry(size = 6u))
        assertNotNull(job)
        assertNull(files.preview)
        val queued = files.queue.entries.first()
        assertEquals(TransferJob.Download(listOf("/srv/notes.txt"), srv, preview = true), queued.job)
        assertEquals("已下载的文件", queued.job.target)
        files.abandon(job!!)
        assertTrue(files.queue.entries.isEmpty())
        assertEquals("hello", copy.readText())
    }

    /** Back leaves the page on top, then the folder, down to `/`. */
    @Test
    fun backGoesFromPagesToFolders() = TestMain.run {
        val files = model()
        assertFalse(files.canGoBack)
        files.path = RemotePath.ancestors("/srv/apps")
        files.show(FilesPage.Transfers)
        files.show(FilesPage.Downloads(downloads, null))
        files.back()
        assertEquals(listOf<FilesPage>(FilesPage.Transfers), files.pages.toList())
        files.back()
        assertEquals(listOf("/srv", "/srv/apps"), files.path)
        files.back()
        files.back()
        assertEquals(emptyList<String>(), files.path)
        assertFalse(files.canGoBack)
    }

    /** A file's details bring it down to look at only when asked, a large one after another yes; leaving them gives that up, but not a download. */
    @Test
    fun leavingAFilesDetailsGivesUpItsPreview() = TestMain.run {
        val files = model()
        val small = FilesPage.Details("/srv/notes.txt", entry())
        files.show(small)
        assertNull(files.running(small))
        files.askToPreview(small)
        assertFalse(small.confirming)
        assertTrue(files.running(small)!!.job.isPreview)
        files.back()
        assertTrue(files.queue.entries.isEmpty())

        val large = FilesPage.Details("/srv/notes.txt", entry(size = 20_971_520u))
        files.show(large)
        files.askToPreview(large)
        assertTrue(large.confirming)
        assertTrue(files.queue.entries.isEmpty())
        files.preview(large)
        assertFalse(large.confirming)
        assertTrue(files.running(large)!!.job.isPreview)
        files.back()
        assertTrue(files.queue.entries.isEmpty())

        files.show(large)
        files.download(large)
        files.back()
        assertEquals(1, files.queue.entries.size)
    }

    @Test
    fun filesHaveTheIconOfTheirKind() {
        val types = listOf("image/png", "audio/mpeg", "video/mp4", "text/markdown", "application/json", "application/gzip", "application/octet-stream")
        assertEquals(
            listOf(
                Lucide.FILE_IMAGE, Lucide.FILE_MUSIC, Lucide.FILE_PLAY, Lucide.FILE_TEXT, Lucide.FILE_TEXT, Lucide.FILE_ARCHIVE, Lucide.FILE,
            ),
            types.map(Opening::iconOf),
        )
    }

    /** What comes down goes where it is on the server, in the host's folder: two of a name in different folders do not meet. */
    @Test
    fun downloadsGoWhereTheyAreOnTheServer() = TestMain.run {
        val files = model()
        files.download(listOf("/srv/a/README.md", "/srv/a/logs"))
        files.download(listOf("/srv/b/README.md"))
        files.download(listOf("/etc/hosts", "/srv/b/notes.txt"))
        val a = File(downloads, "srv/a")
        val b = File(downloads, "srv/b")
        val etc = File(downloads, "etc")
        assertEquals(
            listOf(
                TransferJob.Download(listOf("/srv/a/README.md", "/srv/a/logs"), a, preview = false),
                TransferJob.Download(listOf("/srv/b/README.md"), b, preview = false),
                TransferJob.Download(listOf("/etc/hosts"), etc, preview = false),
                TransferJob.Download(listOf("/srv/b/notes.txt"), b, preview = false),
            ),
            files.queue.entries.map { it.job },
        )
        assertTrue(listOf(a, b, etc).all { it.isDirectory })
        assertEquals(File(a, "README.md").path, files.local("/srv/a/README.md").path)
        assertEquals(downloads.path, files.local("/").path)

        assertEquals("web-1", LocalFiles.folderName("web-1"))
        assertEquals("prod-web- 1", LocalFiles.folderName("prod/web: 1"))
        assertEquals("hidden", LocalFiles.folderName(" .hidden "))
        assertEquals("Host", LocalFiles.folderName(".."))
    }

    /** What is picked in another app is copied first, then goes up as one batch, which takes its copies with it. */
    @Test
    fun filesPickedGoUpAsOneBatch() = TestMain.run {
        val source = File(test.folder, "picked").apply { mkdirs() }
        val a = File(source, "notes.txt").apply { writeText("a") }
        val b = File(source, "b/notes.txt").apply {
            parentFile!!.mkdirs()
            writeText("b")
        }
        val files = model()
        files.upload(listOf(PickedFile("notes.txt") { a.inputStream() }, PickedFile("notes.txt") { b.inputStream() }), "/srv")
        assertEquals(1, files.queue.entries.size)
        val job = files.queue.entries.first().job as TransferJob.Upload
        assertEquals("/srv", job.destination)
        // Two of the same name both go, each in a folder of its own.
        assertEquals(listOf("notes.txt", "notes.txt"), job.sources.map { it.name })
        assertEquals(listOf("a", "b"), job.sources.map { it.readText() })
        assertTrue(job.sources.all { it.path.startsWith(job.staging.path) })
        assertTrue(job.staging.path.startsWith(test.files.uploads.path))
        // What was picked stays where it was.
        assertTrue(a.exists() && b.exists())

        files.end()
        assertFalse(job.staging.exists())
    }

    /** A pick that cannot be read leaves nothing behind, and says why. */
    @Test
    fun aPickThatCannotBeReadSaysWhy() = TestMain.run {
        val files = model()
        files.upload(listOf(PickedFile("gone.txt") { throw java.io.FileNotFoundException("gone.txt") }), "/srv")
        assertTrue(files.queue.entries.isEmpty())
        assertEquals("无法读取选择的文件：gone.txt", files.notice)
        assertTrue(test.files.uploads.listFiles().orEmpty().isEmpty())
    }

    /** 已下载的文件 lists folders first, by name, without hidden files or the parts of downloads under way; deleting takes a folder with all in it. */
    @Test
    fun downloadsListAsTheFilesAppWould() {
        val folder = File(test.folder, "list").apply { mkdirs() }
        File(folder, "b.txt").writeText("b")
        File(folder, "A.txt").writeText("a")
        File(folder, "z").mkdirs()
        File(folder, "z/inner.txt").writeText("i")
        File(folder, ".hidden").writeText("h")
        File(folder, "big.iso.filepart").writeText("p")
        assertEquals(listOf("z", "A.txt", "b.txt"), LocalFiles.list(folder).map { it.name })
        assertTrue(LocalFiles.list(folder).first().isFolder)
        assertTrue(LocalFiles.list(File(folder, "missing")).isEmpty())

        LocalFiles.delete(File(folder, "z"))
        assertFalse(File(folder, "z").exists())
    }
}
