package com.shellrs.android.describe

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.Failure
import com.shellrs.core.FailureLink
import com.shellrs.core.JournalError
import com.shellrs.core.SftpStatus
import com.shellrs.core.UploadError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** SFTP failures read as the desktop reads them: a link that says what lies under it in its own sentence ends the chain. */
class DescribeSftpTest {
    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun aLayerSaysItsCauseInItsOwnSentence() {
        val failed = Failure(
            listOf(FailureLink.Upload(UploadError.Failed), FailureLink.Journal(JournalError.UNREADABLE), FailureLink.Other("denied")),
            false,
        )
        val text = Describe.failure(failed)
        assertTrue(text, text.endsWith("denied"))
        assertEquals(text, 2, text.split("denied").size)
        assertTrue(text, text.contains(Describe.journal(JournalError.UNREADABLE)))
        // A question shows the first link, which says it all.
        assertEquals(text, Describe.firstLink(failed))

        // A notice shows only the first link; a detail all of it.
        val unsaved = Failure(listOf(FailureLink.Journal(JournalError.UNSAVED), FailureLink.Other("disk full")), false)
        assertEquals(Describe.journal(JournalError.UNSAVED), Describe.firstLink(unsaved))
        assertEquals("${Describe.journal(JournalError.UNSAVED)}: disk full", Describe.failure(unsaved))
    }

    @Test
    fun theServersWordsShowOnlyWhenTheyAddSomething() {
        assertEquals("服务器报告操作失败", Describe.sftpStatus(SftpStatus.FAILURE, "Failure"))
        assertEquals("disk quota exceeded", Describe.sftpStatus(SftpStatus.FAILURE, "disk quota exceeded"))
        assertEquals("没有权限", Describe.sftpStatus(SftpStatus.PERMISSION_DENIED, ""))
    }
}
