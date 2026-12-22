package com.shellrs.android.history

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.HistoryEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/** 历史命令's wording and search, as the desktop's. As iOS's `HistoryModelTests`. */
class HistoryModelTest {
    private val now = 1_700_000_000L

    @After
    fun tearDown() {
        Words.source = TestWords.chinese
    }

    @Test
    fun whenItRanIsHowLongAgoThenTheDay() {
        Words.source = TestWords.chinese
        val utc = ZoneOffset.UTC
        assertEquals("刚刚", HistoryModel.whenRan(now - 59, now, utc))
        // A host whose clock runs ahead.
        assertEquals("刚刚", HistoryModel.whenRan(now + 300, now, utc))
        assertEquals("5 分钟前", HistoryModel.whenRan(now - 5 * 60, now, utc))
        assertEquals("3 小时前", HistoryModel.whenRan(now - 3 * 3600 - 59, now, utc))
        assertEquals("30 天前", HistoryModel.whenRan(now - 30 * 86400, now, utc))
        assertEquals("2023-10-14", HistoryModel.whenRan(now - 31 * 86400, now, utc))

        Words.source = TestWords.english
        assertEquals("1 minute ago", HistoryModel.whenRan(now - 60, now, utc))
        assertEquals("2 days ago", HistoryModel.whenRan(now - 2 * 86400, now, utc))
    }

    @Test
    fun theSummarySaysWhenAndHowOften() {
        Words.source = TestWords.chinese
        val utc = ZoneOffset.UTC
        assertEquals("执行 1 次", HistoryModel.summary(HistoryEntry("ls", null, 1u), now, utc))
        assertEquals("5 分钟前 · 执行 3 次", HistoryModel.summary(HistoryEntry("ls", now - 300, 3u), now, utc))
        Words.source = TestWords.english
        assertEquals("Ran once", HistoryModel.summary(HistoryEntry("ls", null, 1u), now, utc))
        assertEquals("Just now · Ran 2 times", HistoryModel.summary(HistoryEntry("ls", now, 2u), now, utc))
    }

    @Test
    fun aSearchWantsEveryWordInAnyCase() {
        assertTrue(HistoryModel.matches("docker compose up -d", ""))
        assertTrue(HistoryModel.matches("docker compose up -d", "UP  docker"))
        assertFalse(HistoryModel.matches("docker compose up -d", "docker down"))
        assertEquals("cd /tmp ↵ ls", HistoryModel.oneLine("cd /tmp\nls"))
    }
}
