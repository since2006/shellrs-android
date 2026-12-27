package com.shellrs.android.docker

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.ChannelError
import com.shellrs.core.ContainerCommand
import com.shellrs.core.DockerBody
import com.shellrs.core.DockerObject
import com.shellrs.core.DockerSection
import com.shellrs.core.Failure
import com.shellrs.core.FailureLink
import com.shellrs.core.SshException
import com.shellrs.core.dockerCommand
import com.shellrs.core.dockerControlCommand
import com.shellrs.core.dockerRemoveCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Docker beside a terminal: its lists, what is asked first, and what a command says after. */
class DockerModelTest {
    private var told = "@@status 0\n"
    private val host = FakeHost { if (it == dockerCommand()) LISTED else error("not a reading: $it") }

    /** What starts, stops and removes goes over the slow way, which waits for it. */
    private val slow = FakeHost { told }
    private val patience = mutableListOf<UInt>()

    private suspend fun slowly(command: String, seconds: UInt): ByteArray {
        patience += seconds
        return slow.exec(command)
    }

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun theHostsListsAreCountedAndProjectsFold() = TestMain.run {
        val model = DockerModel(host::exec, ::slowly, this)
        model.read()
        waitUntil("read") { !model.reading }
        assertNull(model.unread)
        assertEquals("1 个运行中，共 3 个", model.summary)
        assertEquals("Docker 26.0.0 · Compose 2.25.0", model.engine)
        assertEquals(listOf(3, 2, 1, 1), DockerTab.entries.map(model::count))
        val shop = model.read!!.projects.single()
        // Several containers would push the rest of the list down.
        assertFalse(model.isUnfolded(shop))
        model.toggle(shop)
        assertTrue(model.isUnfolded(shop))
        // Kept over the next reading.
        model.read()
        waitUntil("read again") { !model.reading }
        assertTrue(model.isUnfolded(model.read!!.projects.single()))
        assertEquals("tesla", model.container("ccc333")!!.name)
        assertNull(model.container("gone"))
        assertEquals(listOf("shop-web"), model.item(DockerObject.VOLUME, "www")!!.usedBy)
    }

    @Test
    fun whatTakesSomethingAwayAsksFirst() {
        val one = Containers("web", listOf("a"), project = false)
        val all = Containers("shop", listOf("a", "b"), project = true)
        assertNull(DockerModel.question(one, ContainerCommand.START))
        assertNull(DockerModel.question(all, ContainerCommand.START))
        assertEquals("停止容器“web”？", DockerModel.question(one, ContainerCommand.STOP)!!.first)
        assertEquals("停止项目“shop”？", DockerModel.question(all, ContainerCommand.STOP)!!.first)
        assertEquals("重启项目“shop”？", DockerModel.question(all, ContainerCommand.RESTART)!!.first)
        val volume = DockerModel.question(Removal(DockerObject.VOLUME, "old", "old"))
        assertEquals("删除卷“old”？" to "卷里的数据会一起删除，不能恢复。", volume)
    }

    @Test
    fun aCommandSaysWhatItDidAndTheListsAreReadAgain() = TestMain.run {
        val model = DockerModel(host::exec, ::slowly, this)
        model.read()
        waitUntil("read") { !model.reading }
        val shop = Containers(model.read!!.projects.single())
        var done = 0
        model.control(shop, ContainerCommand.STOP) { done++ }
        assertEquals("shop", model.busy)
        // One at a time.
        model.control(shop, ContainerCommand.START) { done += 10 }
        waitUntil("stopped") { done == 1 && !model.reading }
        assertNull(model.busy)
        assertEquals("项目“shop”已停止", model.notice)
        assertEquals("all of it at once", listOf(dockerControlCommand(shop.ids, ContainerCommand.STOP)), slow.commands)
        assertEquals("read before and after", 2, host.commands.size)

        // Refused: said why, and what is open stays open.
        told = "Error response from daemon: volume is in use\n@@status 1\n"
        var removed = false
        model.remove(Removal(DockerObject.VOLUME, "old", "old")) { removed = true }
        waitUntil("refused") { model.problem != null && !model.reading }
        assertEquals("无法删除卷“old”：volume is in use", model.problem)
        assertFalse(removed)
        told = "old\n@@status 0\n"
        model.remove(Removal(DockerObject.VOLUME, "old", "old")) { removed = true }
        waitUntil("removed") { removed && !model.reading }
        assertEquals("卷“old”已删除", model.notice)
        assertEquals(dockerRemoveCommand(DockerObject.VOLUME, "old"), slow.commands.last())
        assertEquals("longer for each container to stop", listOf(50u, 30u, 30u), patience)
    }

    @Test
    fun oneThatOutlastsTheWaitIsNotSaidToHaveFailed() = TestMain.run {
        val model = DockerModel(host::exec, ::slowly, this)
        slow.answer = { throw SshException.Failed(Failure(listOf(FailureLink.Channel(ChannelError.EXEC_TIMEOUT)), network = false)) }
        model.control(Containers("web", listOf("aaa111"), project = false), ContainerCommand.STOP)
        waitUntil("given up on") { model.problem != null && !model.reading }
        assertEquals("还没有等到“web”的结果，操作可能仍在进行，请稍后刷新查看。", model.problem)
        assertNull(model.busy)
        assertNull(model.notice)
        assertNotNull("read again all the same", model.read)

        slow.answer = { throw SshException.Failed(Failure(listOf(FailureLink.Channel(ChannelError.EXEC_LOST)), network = true)) }
        model.problem = null
        model.control(Containers("web", listOf("aaa111"), project = false), ContainerCommand.STOP)
        waitUntil("lost") { model.problem != null && !model.reading }
        assertTrue(model.problem!!, model.problem!!.startsWith("无法停止容器“web”："))
    }

    @Test
    fun detailsAndLogsSayWhyThereAreNone() = TestMain.run {
        val model = DockerModel(host::exec, ::slowly, this)
        host.answer = { """[{"Name":"www","Driver":"local"}]""" }
        val details = model.details(DockerObject.VOLUME, "www", listOf("shop-web")).getOrThrow()
        assertEquals(DockerBody.Names(listOf("shop-web")), details.single { it.section == DockerSection.USERS }.body)
        host.answer = { "[]" }
        assertEquals("读不到这个卷：它可能已经被删除", model.details(DockerObject.VOLUME, "www").exceptionOrNull()?.message)
        // A name that could be a command is never sent.
        host.commands.clear()
        assertEquals("读不到这个容器：它可能已经被删除", model.logs("$(reboot)").exceptionOrNull()?.message)
        assertEquals(emptyList<String>(), host.commands)
        host.answer = { "\n" }
        assertEquals("没有输出", model.logs("aaa111").exceptionOrNull()?.message)
        host.answer = { "one\ntwo\n" }
        assertEquals("one\ntwo", model.logs("aaa111").getOrThrow())
        host.answer = { throw SshException.NotConnected() }
        assertNotNull(model.logs("aaa111").exceptionOrNull())
    }

    @Test
    fun aHostWithoutDockerOrWithoutLeaveSaysSo() = TestMain.run {
        val model = DockerModel(host::exec, ::slowly, this)
        suspend fun unread(answer: () -> String): ToolProblem? {
            host.answer = { answer() }
            model.read()
            waitUntil("read") { !model.reading }
            return model.unread
        }
        assertEquals(ToolProblem.Missing, unread { "@@missing\nLinux\n" })
        assertEquals(ToolProblem.Unsupported(null), unread { "" })
        val refused = unread { "@@version\nsudo: a password is required\n" } as ToolProblem.Failed
        assertTrue(refused.reason, refused.reason.startsWith("没有权限"))
        assertEquals(ToolProblem.NotConnected, unread { throw SshException.NotConnected() })
        assertNull(unread { LISTED })
    }

    private companion object {
        const val LABELS = "com.docker.compose.project=shop,com.docker.compose.project.working_dir=/srv/shop"
        val LISTED = """
            @@version
            26.0.0
            @@compose
            2.25.0
            @@containers
            {"ID":"aaa111","Image":"nginx","Labels":"$LABELS","Mounts":"www","Names":"shop-web","Networks":"shop_default","Ports":"0.0.0.0:80->80/tcp","State":"running"}
            {"ID":"bbb222","Image":"redis","Labels":"$LABELS","Names":"shop-cache","Networks":"shop_default","State":"exited"}
            {"ID":"ccc333","Image":"hello-world","Labels":"","Names":"tesla","Networks":"bridge","State":"exited"}
            @@volumes
            {"Driver":"local","Name":"www"}
            {"Driver":"local","Name":"old"}
            @@images
            {"ID":"0f0f0f0f0f0f","Repository":"nginx","Size":"187MB","Tag":"latest"}
            @@networks
            {"Driver":"bridge","ID":"n1","Name":"bridge","Scope":"local"}
        """.trimIndent() + "\n"
    }
}
