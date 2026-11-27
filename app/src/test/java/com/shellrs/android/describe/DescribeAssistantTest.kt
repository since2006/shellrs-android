package com.shellrs.android.describe

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.AssistantException
import com.shellrs.core.AssistantFailure
import com.shellrs.core.ProviderErrorKind
import com.shellrs.core.TurnEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 助手's failures and notes in words of their own, in both languages, as the desktop words them. */
class DescribeAssistantTest {
    @Test
    fun everyFailureHasWords() {
        for (words in listOf(TestWords.chinese, TestWords.english)) {
            Words.source = words
            val said = ProviderErrorKind.entries.map { Describe.provider(it, null) } +
                listOf(
                    Describe.assistant(AssistantFailure.Store("disk full")),
                    Describe.assistant(AssistantFailure.NotFound),
                    Describe.assistant(AssistantException.NoProvider()),
                    Describe.assistant(AssistantException.NotConnected()),
                    Describe.assistant(AssistantException.Unavailable("no file")),
                ) + TurnEnd.entries.mapNotNull(Describe::turnEnd)
            assertEquals(said.toString(), said.size, said.toSet().size)
            assertTrue(said.none { it.isBlank() })
            assertFalse(said.toString(), said.any { Regex("%\\d").containsMatchIn(it) })
            assertNull(Describe.turnEnd(TurnEnd.DONE))
        }
    }

    @Test
    fun whatTheServiceSaidComesAfter() {
        Words.source = TestWords.chinese
        assertEquals(
            "账户余额或额度用完了（Insufficient Balance）",
            Describe.assistant(AssistantFailure.Provider(ProviderErrorKind.QUOTA_EXHAUSTED, 402u, "Insufficient Balance")),
        )
        assertEquals("连不上模型服务", Describe.provider(ProviderErrorKind.NETWORK, " "))
        assertTrue(Describe.keyRejected(AssistantException.Provider(ProviderErrorKind.KEY_REJECTED, 401u, null)))
        assertFalse(Describe.keyRejected(AssistantException.Provider(ProviderErrorKind.NETWORK, null, null)))
        Words.source = TestWords.english
        assertEquals(
            "The model service is busy. Try again later (overloaded)",
            Describe.provider(ProviderErrorKind.OVERLOADED, "overloaded"),
        )
    }
}
