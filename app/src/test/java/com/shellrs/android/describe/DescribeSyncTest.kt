package com.shellrs.android.describe

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.core.Attention
import com.shellrs.core.LoginProblem
import com.shellrs.core.PasswordProblem
import com.shellrs.core.S3Login
import com.shellrs.core.SecretProblem
import com.shellrs.core.StorageProblem
import com.shellrs.core.SyncFailure
import com.shellrs.core.SyncLocation
import com.shellrs.core.checkNewSyncPassword
import com.shellrs.core.checkS3Login
import com.shellrs.core.checkSyncPassword
import com.shellrs.core.checkWebdavLogin
import com.shellrs.core.minSyncPasswordLength
import com.shellrs.core.randomSyncPassword
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Sync's words for what is typed and what went wrong, as the desktop's. */
class DescribeSyncTest {
    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun aPasswordAsTyped() {
        assertEquals(PasswordProblem.TOO_SHORT, checkNewSyncPassword("", ""))
        assertEquals(PasswordProblem.MISSING, checkSyncPassword(""))
        assertEquals(PasswordProblem.TOO_SHORT, checkNewSyncPassword("short", "short"))
        assertEquals(PasswordProblem.MISMATCH, checkNewSyncPassword("correct horse battery", "correct horse"))
        assertNull(checkSyncPassword("correct horse battery"))
        assertEquals("同步密码至少要 ${minSyncPasswordLength()} 个字符。", Describe.password(PasswordProblem.TOO_SHORT))
        val random = randomSyncPassword()
        assertNull(checkNewSyncPassword(random, random))
    }

    @Test
    fun aLoginAsTyped() {
        try {
            checkWebdavLogin("ftp://dav.example.com", "me", "pw")
            fail("an ftp address")
        } catch (e: LoginProblem) {
            assertEquals("地址要以 https:// 或 http:// 开头，比如 https://dav.example.com/ShellRS。", Describe.login(e))
        }
        val login = checkWebdavLogin("https://dav.example.com/ShellRS", "me", "pw")
        assertEquals(SyncLocation.WebDav("https://dav.example.com/ShellRS", "me"), login.location)
        assertEquals("pw", login.login)

        try {
            checkS3Login(S3Login("https://s3.example.com", "", "", "", false, "id", "key"))
            fail("no bucket")
        } catch (e: LoginProblem.BucketInvalid) {
            assertEquals("输入存储桶的名称。", Describe.login(e))
        }
        // What is not about the fields is said as sync says it.
        assertEquals("同步密码不对。", Describe.login(SyncFailure.WrongPassword()))
    }

    @Test
    fun whatTheStorageSaid() {
        assertEquals(
            "同步的位置拒绝了访问：检查用户名和密码，或文件夹的权限。",
            Describe.sync(SyncFailure.Storage(StorageProblem.Unauthorized)),
        )
        assertEquals("同步文件夹暂时用不了：503", Describe.sync(SyncFailure.Storage(StorageProblem.Unavailable("503"))))
        assertEquals("这次同步会删除 120 条记录中的 100 条。", Describe.sync(SyncFailure.MassDelete(100u, 120u)))
        assertEquals("macOS", Describe.platform("macos"))
        assertEquals("haiku", Describe.platform("haiku"))
    }

    /** Each failure and each attention in words of its own, in both languages. */
    @Test
    fun everyFailureHasWords() {
        val failures = listOf(
            SyncFailure.Unavailable(), SyncFailure.NotSetUp(), SyncFailure.InProgress(), SyncFailure.Busy(),
            SyncFailure.NoKeyring(), SyncFailure.NoLogin(), SyncFailure.Keychain(SecretProblem.Unavailable),
            SyncFailure.NotSaved("d"), SyncFailure.StateNotSaved("d"), SyncFailure.VaultMissing(), SyncFailure.VaultExists(),
            SyncFailure.VaultTooNew(9u), SyncFailure.BadVault("d"), SyncFailure.WrongPassword(), SyncFailure.NeedsPassword(),
            SyncFailure.VaultReplaced(), SyncFailure.StateUnreadable("d"), SyncFailure.MassDelete(1u, 2u),
            SyncFailure.ReadOnly(9u), SyncFailure.Random(), SyncFailure.Password(PasswordProblem.MISMATCH),
            SyncFailure.OtherPlace(), SyncFailure.NoSuchDevice(), SyncFailure.LocationNotSaved("d"), SyncFailure.Closed(),
            SyncFailure.BadSetupCode(), SyncFailure.SetupCodeTooNew(), SyncFailure.SetupCodeWrongPassword(),
        ) + listOf(
            StorageProblem.NotFound, StorageProblem.PreconditionFailed, StorageProblem.TooLarge, StorageProblem.Timeout,
            StorageProblem.Unauthorized, StorageProblem.Unavailable("d"), StorageProblem.Io("d"),
        ).map { SyncFailure.Storage(it) }
        val attentions = listOf(Attention.NeedsPassword, Attention.VaultReplaced, Attention.Removed, Attention.MassDelete(3u, 9u), Attention.LoginRefused)
        for (words in listOf(TestWords.chinese, TestWords.english)) {
            Words.source = words
            val said = failures.map(Describe::sync)
            assertEquals(said.toString(), said.size, said.toSet().size)
            assertTrue(said.none { it.isBlank() })
            val asked = attentions.map(Describe::attention)
            assertEquals(asked.size, asked.toSet().size)
        }
        Words.source = TestWords.english
        assertEquals("This sync would delete 1 record. It waits for you to agree.", Describe.attention(Attention.MassDelete(1u, 9u)))
        assertFalse(Describe.password(PasswordProblem.TOO_SHORT).contains("%"))
    }
}
