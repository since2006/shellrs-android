package com.shellrs.android.files

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.TransferDetail
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferOutcome
import com.shellrs.core.TransferPhase
import com.shellrs.core.TransferProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** The queue's bookkeeping, as the desktop's tests have it. */
class TransferQueueTest {
    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    private fun upload(name: String) = TransferJob.Upload(listOf(File("/tmp/$name")), "/srv", File("/tmp/staging"))

    private fun TransferQueue.report(phase: TransferPhase, failed: ULong = 0u) = onProgress(progress(phase, failed))

    private val TransferQueue.states: List<TransferEntry.State>
        get() = entries.map { it.state }

    @Test
    fun batchesRunOneAfterAnother() {
        val queue = TransferQueue()
        val first = queue.push(upload("a"))
        val second = queue.push(upload("b"))
        assertEquals(first, queue.startNext()?.id)
        // The first holds the engine.
        assertNull(queue.startNext())
        queue.report(TransferPhase.TRANSFERRING)
        queue.report(TransferPhase.COMPLETED)
        assertEquals(listOf(TransferEntry.State.DONE, TransferEntry.State.PENDING), queue.states)
        assertEquals(second, queue.startNext()?.id)
        assertEquals(1, queue.unfinishedCount)
    }

    @Test
    fun aStoppedBatchHoldsTheQueueUntilResumedOrTakenOff() {
        val queue = TransferQueue()
        val first = queue.push(upload("a"))
        val second = queue.push(upload("b"))
        queue.startNext()
        queue.report(TransferPhase.STOPPED)
        assertNull(queue.startNext())
        assertEquals(first, queue.head?.id)

        // Taken off, it stays listed, and the next goes.
        assertEquals(TransferEntry.State.REMOVED, queue.remove(first)?.state)
        assertEquals("已移出", queue.entries.first().status)
        assertEquals(second, queue.startNext()?.id)
    }

    @Test
    fun waitingAndEndedBatchesCanBeRemovedButARunningOneCannot() {
        val queue = TransferQueue()
        val running = queue.push(upload("a"))
        val waiting = queue.push(upload("b"))
        queue.startNext()
        queue.report(TransferPhase.TRANSFERRING)
        assertNull(queue.remove(running))
        assertNotNull(queue.remove(waiting))
        assertEquals(listOf(running), queue.entries.map { it.id })

        queue.report(TransferPhase.COMPLETED)
        assertTrue(queue.hasFinished)
        assertEquals(listOf(running), queue.clearFinished().map { it.id })
        assertTrue(queue.entries.isEmpty())
    }

    @Test
    fun eachStateReadsInWords() {
        val queue = TransferQueue()
        queue.push(upload("a"))
        assertEquals("等待中", queue.entries[0].status)
        queue.startNext()
        assertEquals("正在扫描", queue.entries[0].status)
        queue.report(TransferPhase.WAITING)
        assertEquals("等待回答", queue.entries[0].status)
        queue.onProgress(progress(TransferPhase.TRANSFERRING).copy(fraction = 0.294f))
        assertEquals("29%", queue.entries[0].status)
        queue.report(TransferPhase.COMPLETED, failed = 2u)
        assertEquals("部分失败（2 项）", queue.entries[0].status)

        queue.push(upload("b"))
        queue.startNext()
        queue.report(TransferPhase.STOPPED)
        queue.abandonHead(Removal.Discarded)
        assertEquals("已丢弃续传进度", queue.entries[1].status)
    }

    /** A batch none of which was copied says why; one some of which was only says how many were not. */
    @Test
    fun aFailedBatchSaysWhy() {
        val queue = TransferQueue()
        queue.push(upload("a"))
        queue.startNext()
        assertNull(queue.entries[0].failure)
        queue.report(TransferPhase.COMPLETED, failed = 1u)
        assertEquals("部分失败（1 项）", queue.entries[0].failure)

        queue.push(upload("b"))
        queue.startNext()
        queue.onProgress(progress(TransferPhase.COMPLETED, failed = 1u).copy(succeeded = 2u))
        assertNull(queue.entries[1].failure)

        queue.push(upload("c"))
        queue.startNext()
        queue.abandonHead(Removal.NotStarted("没有权限"))
        assertEquals("无法开始：没有权限", queue.entries[2].failure)
    }

    /** What needs looking at comes first; a batch of one has nothing more to say than its row does. */
    @Test
    fun theItemsThatFailedComeFirst() {
        val queue = TransferQueue()
        fun ended(vararg outcomes: TransferOutcome) = progress(TransferPhase.COMPLETED)
            .copy(details = outcomes.mapIndexed { index, outcome -> TransferDetail("/srv/$index", outcome, null) })
        queue.push(upload("a"))
        queue.startNext()
        queue.onProgress(ended(TransferOutcome.DONE, TransferOutcome.SKIPPED, TransferOutcome.DONE, TransferOutcome.FAILED))
        assertEquals(listOf("/srv/3", "/srv/1", "/srv/0", "/srv/2"), queue.entries[0].items.map { it.path })
        queue.push(upload("b"))
        queue.startNext()
        queue.onProgress(ended(TransferOutcome.FAILED))
        assertTrue(queue.entries[1].items.isEmpty())
    }

    /** A session that went away under a batch stops it; the next session has to be handed it again. */
    @Test
    fun aBatchTheEngineLostStopsAndStartsOver() {
        val queue = TransferQueue()
        queue.push(upload("a"))
        queue.startNext()
        queue.stopHead()
        assertEquals(listOf(TransferEntry.State.STOPPED), queue.states)
        queue.restartHead()
        assertEquals(listOf(TransferEntry.State.ACTIVE), queue.states)
        assertEquals("正在扫描", queue.entries[0].status)
    }

    @Test
    fun aBatchSaysWhatItCopiesWhere() {
        assertEquals("a", upload("a").title)
        assertEquals("/srv", upload("a").target)
        val download = TransferJob.Download(listOf("/etc/hosts", "/etc/motd"), File("/tmp"), preview = false)
        assertEquals("2 个项目", download.title)
        assertEquals("已下载的文件", download.target)
        assertEquals(TransferDirection.DOWNLOAD, download.direction)
        assertTrue(download.copy(preview = true).isPreview)
    }

    @Test
    fun remotePaths() {
        assertEquals("/etc", RemotePath.join("/", "etc"))
        assertEquals("/home/me/a b", RemotePath.join("/home/me", "a b"))
        assertEquals("me", RemotePath.name("/home/me/"))
        assertEquals("/", RemotePath.name("/"))
        assertEquals(listOf("/home", "/home/me"), RemotePath.ancestors("/home/me"))
        assertEquals(emptyList<String>(), RemotePath.ancestors("/"))
        assertEquals("/home", RemotePath.parent("/home/me"))
        assertEquals("/", RemotePath.parent("/etc"))
        assertEquals("/", RemotePath.parent("/"))
        val folders = RemotePath.byFolder(listOf("/a/x", "/b/y", "/a/z"))
        assertEquals(listOf("/a", "/b"), folders.map { it.first })
        assertEquals(listOf(listOf("/a/x", "/a/z"), listOf("/b/y")), folders.map { it.second })
    }

    @Test
    fun aTypedNameIsCheckedAsTheDesktopDoes() {
        assertEquals("名称不能为空", FileName.problem("", emptyList()))
        assertEquals("名称不能是「.」或「..」", FileName.problem("..", emptyList()))
        assertEquals("名称不能包含「/」", FileName.problem("a/b", emptyList()))
        assertEquals("已有名为「a」的项目", FileName.problem("a", listOf("a")))
        assertNull(FileName.problem("b", listOf("a")))
    }

    /** Numbers by their value and letters whatever their case, as Finder sorts; names alike but for case keep one order. */
    @Test
    fun namesSortAsFinderSortsThem() {
        val names = listOf("file10.txt", "File2.txt", "file1.txt", "b", "a", "file01.txt", "A")
        assertEquals(listOf("A", "a", "b", "file01.txt", "file1.txt", "File2.txt", "file10.txt"), names.sortedWith(NaturalOrder))
        assertTrue(NaturalOrder.compare("v1.9", "v1.10") < 0)
        assertEquals(0, NaturalOrder.compare("same", "same"))
    }
}

/** A batch's progress at [phase], nothing else known. */
fun progress(phase: TransferPhase, failed: ULong = 0u) = TransferProgress(
    direction = TransferDirection.UPLOAD, phase = phase, current = "", completedBytes = 0u, totalBytes = 0u,
    total = 1u, succeeded = 0u, skipped = 0u, failed = failed, deleted = 0u, bytesPerSecond = 0u,
    fraction = 0f, remainingSeconds = null, elapsedSeconds = 0u, note = null, details = emptyList(),
)
