package com.shellrs.android.hosts

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.HostAuth
import com.shellrs.core.HostRoute
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** How a host's details say its login and its route. */
class HostDetailTest {
    @Before
    fun setUp() {
        Words.source = TestWords.chinese
    }

    @Test
    fun theLoginNamesItsCredential() {
        assertEquals("密码", authSummary(HostAuth.Password) { null })
        assertEquals("使用凭据 · 部署密钥", authSummary(HostAuth.Credential(1u)) { "部署密钥" })
        assertEquals("one deleted", "使用凭据", authSummary(HostAuth.Credential(1u)) { null })
    }

    @Test
    fun theRouteNamesWhatItGoesThrough() {
        val names = mapOf<ULong, String>(1uL to "网关", 2uL to "内网")
        assertEquals("直接连接", routeSummary(HostRoute.Direct, names::get))
        assertEquals("SSH 跳板 · 网关 → 内网", routeSummary(HostRoute.Jump(listOf(1u, 2u)), names::get))
        assertEquals("SSH 跳板 · 网关 → 已删除的主机", routeSummary(HostRoute.Jump(listOf(1u, null)), names::get))
        assertEquals("代理命令 · nc %h %p", routeSummary(HostRoute.ProxyCommand("nc %h %p"), names::get))
    }
}
