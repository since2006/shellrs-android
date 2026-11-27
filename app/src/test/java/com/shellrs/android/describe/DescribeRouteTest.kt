package com.shellrs.android.describe

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.AiProviderProblem
import com.shellrs.core.ChannelError
import com.shellrs.core.Failure
import com.shellrs.core.FailureLink
import com.shellrs.core.HostProblem
import com.shellrs.core.IoKind
import com.shellrs.core.RouteFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A proxy command's failures, which come from the desktop's hosts, and the store's newer ones, read as the desktop reads them. */
class DescribeRouteTest {
    @Test
    fun aProxyCommandSaysWhyItself() {
        Words.source = TestWords.chinese
        // What the command printed is the reason; the login's view of it going away is not.
        val exited = Failure(
            listOf(FailureLink.Route(RouteFailure.ProxyCommandExited(255, "Permission denied")), FailureLink.ConnectionLost),
            true,
        )
        assertEquals("代理命令已退出（退出码 255）：Permission denied", Describe.failure(exited))
        assertEquals(
            "代理命令被结束，没有输出",
            Describe.failure(Failure(listOf(FailureLink.Route(RouteFailure.ProxyCommandExited(null, ""))), true)),
        )
        // Starting it failed: what the system said is in the sentence.
        val notStarted = Failure(
            listOf(FailureLink.Route(RouteFailure.ProxyCommand), FailureLink.Io(IoKind.NOT_FOUND, "no such file")),
            false,
        )
        assertEquals("无法启动代理命令：${Describe.link(FailureLink.Io(IoKind.NOT_FOUND, ""))}", Describe.failure(notStarted))
        assertEquals(
            "地址或用户名里有空格或特殊字符，不能代入代理命令里的 %h",
            Describe.link(FailureLink.Route(RouteFailure.ProxyCommandUnsafe("h"))),
        )
        assertTrue(Describe.link(FailureLink.Route(RouteFailure.ProxyCommandUnsupported)).contains("电脑"))
    }

    @Test
    fun theNewerCasesHaveWordsOfTheirOwn() {
        val routes = listOf(
            RouteFailure.ProxyCommand,
            RouteFailure.ProxyCommandExited(1, "out"),
            RouteFailure.ProxyCommandExited(1, ""),
            RouteFailure.ProxyCommandExited(null, "out"),
            RouteFailure.ProxyCommandExited(null, ""),
            RouteFailure.ProxyCommandUnsafe("r"),
            RouteFailure.ProxyCommandUnsupported,
            RouteFailure.Proxy,
        )
        for (words in listOf(TestWords.chinese, TestWords.english)) {
            Words.source = words
            val said = routes.map { Describe.link(FailureLink.Route(it)) } +
                listOf(HostProblem.PROXY_COMMAND, HostProblem.PROXY_COMMAND_NEEDS_SSH, HostProblem.PROXY_ADDRESS).map(Describe::host) +
                listOf(ChannelError.EXEC_LOST, ChannelError.EXEC_TIMEOUT).map { Describe.link(FailureLink.Channel(it)) } +
                AiProviderProblem.entries.map(Describe::aiProvider)
            assertEquals(said.toString(), said.size, said.toSet().size)
            assertTrue(said.none { it.isBlank() })
            assertFalse(said.toString(), said.any { Regex("%\\d").containsMatchIn(it) })
        }
    }
}
