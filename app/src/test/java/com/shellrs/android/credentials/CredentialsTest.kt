package com.shellrs.android.credentials

import com.shellrs.android.TEST_KEY
import com.shellrs.android.TEST_PUBLIC_KEY
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.contains
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingCredential
import com.shellrs.android.draft
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.hosts.label
import com.shellrs.android.hosts.summary
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.HostAuth
import com.shellrs.core.KeyAlgorithm
import com.shellrs.core.KeyChange
import com.shellrs.core.KeyProblem
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.checkPrivateKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

class CredentialsTest {
    private val test = TestCore()
    private val hosts = TestMain.run { HostsModel(test.core.store(), test.scope) }

    @After
    fun tearDown() = test.close()

    @Test
    fun aPasswordIsKeptInTheKeychainOnlyAndItsHostsLogInAloneOnceItGoes() = TestMain.run {
        val password = "s3cret-${UUID.randomUUID()}"
        val id = hosts.saveCredential(
            null,
            CredentialDraft("生产 root", CredentialKind.PASSWORD, "root"),
            KeyChange.Keep(SecretChange.Keep),
            SecretChange.Set(password),
        )
        assertEquals(password, hosts.savedSecret(SavedSecret.CredentialPassword(id)))
        assertFalse("a password in the data folder", test.storedBytes().contains(password.toByteArray()))

        val host = hosts.save(null, draft(user = "", auth = HostAuth.Credential(id)), SecretChange.Keep)
        assertEquals("root", hosts.host(host)?.user)
        val credential = hosts.credential(id)!!
        assertEquals(listOf(host), hosts.hostsUsing(credential))
        assertNotNull(Describe.deletingCredential(credential, usedBy = 1))

        hosts.delete(credential)
        assertTrue(hosts.credentials.isEmpty())
        // Its hosts keep the user and ask for a password of their own.
        assertEquals(HostAuth.Password, hosts.host(host)?.auth)
        assertEquals("root", hosts.host(host)?.user)
    }

    @Test
    fun aPastedKeyIsKeptWithItsPublicKey() = TestMain.run {
        val info = checkPrivateKey(TEST_KEY)
        assertFalse(info.encrypted)
        assertTrue("${info.publicKey}", info.publicKey?.startsWith(TEST_PUBLIC_KEY) == true)

        val id = hosts.saveCredential(
            null,
            CredentialDraft("key", CredentialKind.KEY, "deploy"),
            KeyChange.Text(TEST_KEY, null),
            SecretChange.Keep,
        )
        assertEquals("deploy · ${CredentialKind.KEY.label}", hosts.credential(id)?.summary)
        assertTrue(test.core.store().publicKey(id)?.startsWith(TEST_PUBLIC_KEY) == true)
    }

    @Test
    fun aPublicKeyIsNoPrivateKey() = TestMain.run {
        try {
            checkPrivateKey(TEST_PUBLIC_KEY)
            fail("a public key passed for a private one")
        } catch (e: KeyProblem.PublicKey) {
        }
        try {
            hosts.saveCredential(
                null,
                CredentialDraft("key", CredentialKind.KEY, ""),
                KeyChange.Text(TEST_PUBLIC_KEY, null),
                SecretChange.Keep,
            )
            fail("a public key was saved")
        } catch (e: Exception) {
            assertEquals(Describe.key(KeyProblem.PublicKey()), Describe.store(e))
        }
        assertTrue(hosts.credentials.isEmpty())
    }

    @Test
    fun aGeneratedKeyIsEncryptedWithAPassphraseKeptInTheKeychainOnly() = TestMain.run {
        val passphrase = "phrase-${UUID.randomUUID()}"
        val key = test.core.store().generateKey(KeyAlgorithm.ED25519)
        val line = key.publicKey("phone")
        assertTrue(line, line.startsWith("ssh-ed25519 ") && line.endsWith(" phone"))

        val id = hosts.saveCredential(
            null,
            CredentialDraft("phone", CredentialKind.KEY, ""),
            KeyChange.Generated(key, passphrase),
            SecretChange.Keep,
        )
        assertEquals(passphrase, hosts.savedSecret(SavedSecret.Passphrase(id)))
        assertFalse("a passphrase in the data folder", test.storedBytes().contains(passphrase.toByteArray()))

        // Kept as it is, its passphrase changed.
        hosts.saveCredential(
            id,
            CredentialDraft("phone", CredentialKind.KEY, ""),
            KeyChange.Keep(SecretChange.Clear),
            SecretChange.Keep,
        )
        assertNull(hosts.savedSecret(SavedSecret.Passphrase(id)))
    }

    @Test
    fun aSearchFindsTheNameTheUserOrTheKind() = TestMain.run {
        val id = hosts.saveCredential(
            null,
            CredentialDraft("Production", CredentialKind.KEY, "deploy"),
            KeyChange.Text(TEST_KEY, null),
            SecretChange.Keep,
        )
        val credential = hosts.credential(id)!!
        for (query in listOf("", " prod ", "DEPLOY", CredentialKind.KEY.label)) {
            assertTrue(query, credential.matches(query))
        }
        assertFalse(credential.matches("root"))
        assertFalse(credential.matches(CredentialKind.PASSWORD.label))
    }
}
