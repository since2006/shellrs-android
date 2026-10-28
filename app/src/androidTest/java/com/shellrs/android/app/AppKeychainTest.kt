package com.shellrs.android.app

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shellrs.core.KeychainException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.util.UUID

/** The keychain on the device's own AndroidKeyStore, with a key and a file of the test's. */
@RunWith(AndroidJUnit4::class)
class AppKeychainTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-" + UUID.randomUUID()
    private val keychain = AppKeychain(context, alias = name, file = name)

    @After
    fun tearDown() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(name)
        context.deleteSharedPreferences(name)
    }

    @Test
    fun aSecretIsKeptChangedAndDeleted() {
        assertNull(keychain.get("host-1"))
        keychain.set("host-1", "密码 one")
        assertEquals("密码 one", keychain.get("host-1"))
        keychain.set("host-1", "two")
        assertEquals("two", keychain.get("host-1"))
        keychain.delete("host-1")
        assertNull(keychain.get("host-1"))
        // Deleting what is not there is no failure.
        keychain.delete("host-1")
    }

    @Test
    fun accountsAreKeptApart() {
        keychain.set("a", "one")
        keychain.set("b", "two")
        keychain.delete("a")
        assertNull(keychain.get("a"))
        assertEquals("two", keychain.get("b"))
    }

    @Test
    fun whatIsKeptIsReadAgainByTheNextLaunch() {
        keychain.set("a", "one")
        assertEquals("one", AppKeychain(context, alias = name, file = name).get("a"))
    }

    @Test
    fun theFileHoldsNoSecret() {
        keychain.set("a", "hunter2-secret")
        val text = File(context.dataDir, "shared_prefs/$name.xml").readText()
        assertFalse(text, text.contains("hunter2-secret"))
    }

    /** An entry is sealed to its account: copied to another, it does not read. */
    @Test
    fun anEntryCopiedToAnotherAccountDoesNotRead() {
        keychain.set("a", "one")
        val entries = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        entries.edit(commit = true) { putString("b", entries.getString("a", null)) }
        try {
            keychain.get("b")
            fail("another account's entry was read")
        } catch (e: KeychainException.Failed) {
        }
    }
}
