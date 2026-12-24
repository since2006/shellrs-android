package com.shellrs.android.tmux

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.SshException
import com.shellrs.core.TmuxSession
import com.shellrs.core.tmuxCommand
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** tmux beside a terminal: which way it goes into a session, and what is said when it does not. */
class TmuxModelTest {
    private var sessions = LISTED
    private var told = "@@status 0\n"
    private val host = FakeHost { if (it == tmuxCommand()) sessions else told }
    private val typed = mutableListOf<String>()
    private var whyNot: String? = null

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    private fun CoroutineScope.model() = TmuxModel(host::exec, { typed += it; whyNot }, this)

    private suspend fun TmuxModel.sessions(): List<TmuxSession> {
        read()
        waitUntil("read") { !reading }
        return read!!.sessions
    }

    @Test
    fun aTerminalNotInTmuxTypesTheCommand() = TestMain.run {
        val model = model()
        val (train, job) = model.sessions()
        assertNull(model.read!!.current)
        var entered = 0
        model.attach(train) { entered++ }
        model.attach(job) { entered++ }
        model.start("build") { entered++ }
        model.start(null) { entered++ }
        // A name of tmux's own words goes by its id.
        assertEquals(listOf("tmux attach -t train", "tmux attach -t '$2'", "tmux new -s build", "tmux new"), typed)
        assertEquals(4, entered)
        assertTrue(model.reading)
        waitUntil("read after it attached") { !model.reading }

        whyNot = "全屏程序正在运行"
        model.attach(train) { entered++ }
        assertEquals("无法连接 tmux 会话“train”：全屏程序正在运行", model.problem)
        assertEquals(4, entered)
    }

    @Test
    fun aTerminalInTmuxHasItsClientToldBesideTheShell() = TestMain.run {
        sessions = LISTED.replace("@@clients\n", "@@clients\n/dev/pts/3 $1\n")
        val model = model()
        val (train, job) = model.sessions()
        assertEquals("$1", model.read!!.current)
        host.commands.clear()
        var entered = 0
        // Where it is already: nothing to do.
        model.attach(train) { entered++ }
        assertEquals(emptyList<String>(), host.commands)
        model.attach(job) { entered++ }
        waitUntil("switched") { entered == 2 }
        assertTrue(host.commands.first().contains("switch-client"))
        assertEquals(emptyList<String>(), typed)
        waitUntil("read again") { tmuxCommand() in host.commands && !model.reading }

        told = "can't find session: $1\n@@status 1\n"
        model.kill(train)
        waitUntil("refused") { model.problem != null }
        assertEquals("无法结束 tmux 会话“train”：can't find session: $1", model.problem)
        assertNull(model.notice)
        told = "@@status 0\n"
        model.kill(train)
        waitUntil("ended") { model.notice != null }
        assertEquals("tmux 会话“train”已结束", model.notice)
    }

    @Test
    fun aTerminalThatSwitchedUserHasThatUsersSessions() = TestMain.run {
        val model = model()
        model.sessions()
        assertNull(model.read!!.user)
        // `sudo -i` in the terminal, then 刷新.
        sessions = "@@user\n0 root\n" + LISTED.replace("@@clients\n", "@@clients\n/dev/pts/3 $1\n")
        val (train, _) = model.sessions()
        assertEquals("root", model.read!!.user!!.name)
        host.commands.clear()
        model.kill(train)
        waitUntil("ended") { model.notice != null }
        assertTrue(host.commands.first(), host.commands.first().contains("sudo -n -u \"#0\""))

        // Where `sudo` asks for a password: whose they are, and none of them.
        sessions = "@@user\n0 root\n@@denied\n"
        model.read()
        waitUntil("denied") { !model.reading && model.read == null }
        assertEquals(ToolProblem.Failed("终端当前是 root，登录用户无权查看它的 tmux 会话。"), model.unread)
    }

    @Test
    fun aNameIsOneTmuxTakesAndNoOtherSessionHas() = TestMain.run {
        val model = model()
        val (train, job) = model.sessions()
        assertNull(model.nameProblem("build"))
        assertNull("tmux numbers it", model.nameProblem(""))
        assertEquals("请输入会话名称", model.nameProblem("", renaming = train))
        assertEquals("已有名为“train”的会话", model.nameProblem("train"))
        assertNull(model.nameProblem("train", renaming = train))
        assertEquals("已有名为“train”的会话", model.nameProblem("train", renaming = job))
        assertEquals("名称只能用字母、数字、- 和 _，且不能以 - 开头", model.nameProblem("a b"))
    }

    @Test
    fun aFailedReadingKeepsTheListAndSaysWhy() = TestMain.run {
        val model = model()
        model.sessions()
        host.answer = { throw SshException.NotConnected() }
        model.read()
        waitUntil("not connected") { !model.reading }
        assertEquals(ToolProblem.NotConnected, model.unread)
        assertEquals(2, model.read!!.sessions.size)
        host.answer = { "@@missing\n" }
        model.read()
        waitUntil("no tmux") { !model.reading }
        assertEquals(ToolProblem.Missing, model.unread)
        assertNull(model.read)
    }

    private companion object {
        const val LISTED = "@@version\ntmux 3.4\n@@tty\npts/3\n@@clients\n@@sessions\n$1:1:2:train:/root\n$2:0:1:my job:/srv\n@@status 0\n"
    }
}
