package com.shellrs.android.hosts

import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.closedPort
import com.shellrs.android.describe.Describe
import com.shellrs.android.draft
import com.shellrs.android.waitUntil
import com.shellrs.core.HostProblem
import com.shellrs.core.StoreException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The host form's 测试连接: as iOS's tests of it in `StatusModelTests`. */
class ConnectionTestTest {
    private val test = TestCore()

    @After
    fun tearDown() = test.close()

    @Test
    fun aTestSaysWhyItCouldNotConnectAndSavesNothing() = TestMain.run {
        val port = closedPort()
        val connectionTest = ConnectionTest(test.scope)
        connectionTest.run(test.core, null, draft(port = port), password = "secret")
        assertTrue(connectionTest.running)
        waitUntil("the test fails") { !connectionTest.running }
        val outcome = connectionTest.outcome
        assertTrue("$outcome", outcome is ConnectionTest.Outcome.Failed)
        val reason = (outcome as ConnectionTest.Outcome.Failed).reason
        assertTrue(reason, reason.contains("连接被拒绝，该端口上没有服务在监听"))
        assertTrue(test.core.store().hosts().isEmpty())
        assertTrue("the typed password stays in memory", test.keychain.all.isEmpty())
        // Not among the hosts connected lately.
        assertTrue(test.core.store().recentHosts().isEmpty())

        // Checked as saving would check it.
        connectionTest.run(test.core, null, draft(address = " "), password = null)
        assertFalse(connectionTest.running)
        assertEquals(ConnectionTest.Outcome.Failed(Describe.store(StoreException.Host(HostProblem.ADDRESS))), connectionTest.outcome)
        connectionTest.reset()
        assertNull(connectionTest.outcome)
    }

    @Test
    fun stoppingKeepsTheLastOutcomeAndFailingSaysWhy() = TestMain.run {
        val connectionTest = ConnectionTest(test.scope)
        connectionTest.fail("请选择凭据")
        assertEquals(ConnectionTest.Outcome.Failed("请选择凭据"), connectionTest.outcome)
        connectionTest.stop()
        assertEquals(ConnectionTest.Outcome.Failed("请选择凭据"), connectionTest.outcome)
        assertFalse(connectionTest.running)
    }
}
