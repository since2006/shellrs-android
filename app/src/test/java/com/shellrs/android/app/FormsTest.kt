package com.shellrs.android.app

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.credentials.CredentialForm
import com.shellrs.android.credentials.CredentialSubject
import com.shellrs.android.draft
import com.shellrs.android.hosts.HostForm
import com.shellrs.android.hosts.HostSubject
import com.shellrs.android.snippets.CategoryForm
import com.shellrs.android.snippets.CategorySubject
import com.shellrs.android.snippets.SnippetForm
import com.shellrs.android.snippets.SnippetSubject
import com.shellrs.android.sync.PasswordStep
import com.shellrs.android.sync.RemoteKind
import com.shellrs.android.sync.SyncLoginForm
import com.shellrs.android.sync.SyncPasswordForm
import com.shellrs.android.waitUntil
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.HostAuth
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostRoute
import com.shellrs.core.KeyAlgorithm
import com.shellrs.core.KeyChange
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.SyncLocation
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The forms as the pages keep them: what they hold, what is wrong with it and when it is said, and leaving them. */
class FormsTest {
    private val test = TestCore()
    private val model = TestMain.run { AppModel(test.core, MemorySettings(), test.scope, test.files, "Test") }

    @After
    fun tearDown() = test.close()

    private class Step(override var changed: Boolean = false, override val before: OpenForm? = null) : OpenForm() {
        var ended = 0

        override fun end() {
            ended++
        }
    }

    @Test
    fun leavingAsksOnlyWhereSomethingTypedWouldBeLost() = TestMain.run {
        val slot = FormSlot()
        val form = Step()
        slot.open(form)
        slot.back()
        assertNull(slot.form)
        assertEquals(1, form.ended)

        val typed = Step(changed = true)
        slot.open(typed)
        var went = false
        slot.leave { went = true }
        assertSame(typed, slot.form)
        assertFalse(went)
        // The user agrees: it goes, and what was wanted follows.
        typed.leaving!!.invoke()
        assertNull(slot.form)
        assertTrue(went)

        // Another opened over it asks as well; one at work stays.
        slot.open(typed)
        slot.open(form)
        assertSame(typed, slot.form)
        typed.changed = false
        typed.busy = true
        slot.leave()
        assertSame(typed, slot.form)
    }

    @Test
    fun aStepGoesBackToTheOneBeforeWithoutAsking() = TestMain.run {
        val slot = FormSlot()
        val first = Step(changed = true)
        val second = Step(changed = true, before = first)
        slot.open(first)
        slot.step(second)
        slot.back()
        assertSame(first, slot.form)
        assertEquals(1, second.ended)
        assertEquals(0, first.ended)
        // Left from the second, what was typed in the first is lost too.
        slot.step(Step(before = first))
        slot.leave()
        assertNotNull(slot.form?.leaving)
        slot.close()
        assertNull(slot.form)
        assertEquals(1, first.ended)
    }

    @Test
    fun aFieldIsSaidOnceLeftWithSomethingInItOrWhenSaving() = TestMain.run {
        val form = HostForm(model, HostSubject.New(null))
        form.checks.left(HostForm.Field.ADDRESS)
        assertNull(form.checks.of(HostForm.Field.ADDRESS))
        form.port = "99999"
        assertNull(form.checks.of(HostForm.Field.PORT))
        form.checks.left(HostForm.Field.PORT)
        assertNotNull(form.checks.of(HostForm.Field.PORT))
        form.port = "2222"
        assertNull(form.checks.of(HostForm.Field.PORT))

        form.save { error("saved") }
        assertEquals(HostForm.Field.ADDRESS, form.checks.wanted)
        assertNotNull(form.checks.of(HostForm.Field.ADDRESS))
        form.address = "web.example.com"
        assertNull(form.checks.of(HostForm.Field.ADDRESS))
    }

    @Test
    fun aHostIsSavedWithWhatChanged() = TestMain.run {
        val new = HostForm(model, HostSubject.New(null))
        assertFalse(new.changed)
        new.address = " web.example.com "
        new.password = "pw"
        new.onStatus = true
        assertTrue(new.changed)
        var id: ULong? = null
        new.save { id = it }
        waitUntil("saved") { id != null && !new.busy }
        val host = model.hosts.host(id!!)!!
        assertEquals("web.example.com", host.address)
        assertTrue(model.status.isShown(host))

        val edit = HostForm(model, HostSubject.Edit(host))
        waitUntil("the password read") { edit.password == "pw" }
        assertFalse(edit.changed)
        edit.password = ""
        assertTrue(edit.changed)
        id = null
        edit.save { id = it }
        waitUntil("saved") { id != null }
        assertNull(model.hosts.savedSecret(SavedSecret.HostPassword(id!!)))
    }

    @Test
    fun telnetTakesItsUsualPortAndOnlyAPassword() = TestMain.run {
        val key = CredentialForm(model, CredentialSubject.New(generate = false))
        val password = model.hosts.saveCredential(
            null,
            CredentialDraft("root", CredentialKind.PASSWORD, "root"),
            KeyChange.Keep(SecretChange.Keep),
            SecretChange.Set("pw"),
        )
        assertFalse(key.changed)
        val form = HostForm(model, HostSubject.New(null))
        form.auth = HostForm.Auth.CREDENTIAL
        form.credential = password
        form.switch(HostForm.Kind.TELNET)
        assertEquals("23", form.port)
        assertEquals(password, form.credential)
        form.port = "2323"
        form.switch(HostForm.Kind.SSH)
        assertEquals("2323", form.port)
        form.address = "router"
        assertEquals(HostAuth.Credential(password), form.draft().auth)
        assertEquals(HostProtocol.Ssh, form.draft().protocol)
    }

    @Test
    fun aJumpHostIsNeitherItselfNorTakenTwice() = TestMain.run {
        val a = model.hosts.save(null, draft(name = "a"), SecretChange.Keep)
        val b = model.hosts.save(null, draft(name = "b"), SecretChange.Keep)
        val c = model.hosts.save(null, draft(name = "c"), SecretChange.Keep)
        val form = HostForm(model, HostSubject.Edit(model.hosts.host(a)!!))
        form.routeKind = HostForm.RouteKind.JUMP
        assertFalse(form.checks.pass())
        assertEquals(HostForm.Field.JUMPS, form.checks.wanted)
        assertEquals(setOf(b, c), form.jumpsToAdd.map { it.id }.toSet())
        form.jumps += b
        assertEquals(listOf(c), form.jumpsToAdd.map { it.id })
        assertTrue(form.checks.pass())
        assertEquals(HostRoute.Jump(listOf(b)), form.draft().route)
        // Deleted meanwhile, it stands in the way.
        model.hosts.delete(model.hosts.host(b)!!)
        assertFalse(form.checks.pass())
    }

    @Test
    fun aKeyIsMadeForTheFormAndSavedWithIt() = TestMain.run {
        val form = CredentialForm(model, CredentialSubject.New(generate = true))
        assertEquals(CredentialForm.KeySource.GENERATE, form.source)
        form.name = "deploy"
        waitUntil("made") { form.newKey != null }
        assertTrue(form.newKey!!.publicKey(form.comment).endsWith("deploy"))
        form.choose(KeyAlgorithm.ED25519)
        assertNull(form.newKey)
        assertFalse(form.checks.pass())
        waitUntil("made again") { form.newKey != null }
        var id: ULong? = null
        form.save { id = it }
        waitUntil("saved") { id != null }
        assertEquals(CredentialKind.KEY, model.hosts.credential(id!!)?.kind)

        val edit = CredentialForm(model, CredentialSubject.Edit(model.hosts.credential(id!!)!!))
        assertEquals(CredentialForm.KeySource.KEPT, edit.source)
        waitUntil("the public key") { edit.publicKey != null }
        assertFalse(edit.changed)
        edit.choose(CredentialForm.KeySource.PASTE)
        edit.keyText = "not a key"
        assertTrue(edit.pasted is CredentialForm.Pasted.Problem)
        assertFalse(edit.checks.pass())
        edit.end()
    }

    @Test
    fun aLoginIsCheckedFieldByField() = TestMain.run {
        val form = SyncLoginForm(model.sync, test.scope, RemoteKind.WEBDAV, null)
        form.url = "dav.example.com"
        form.checks.left(SyncLoginForm.Field.URL)
        assertNotNull(form.checks.of(SyncLoginForm.Field.URL))
        assertNull(form.checks.of(SyncLoginForm.Field.PASSWORD))
        form.url = "https://dav.example.com/ShellRS"
        assertTrue(form.checks.of(SyncLoginForm.Field.URL) == null)
        assertFalse(form.checks.pass())
        assertEquals(SyncLoginForm.Field.USERNAME, form.checks.wanted)
        form.username = "deploy"
        form.password = "pw"
        assertTrue(form.checks.pass())

        val bucket = SyncLoginForm(model.sync, test.scope, RemoteKind.S3, null)
        assertEquals("ShellRS", bucket.prefix)
        assertFalse(bucket.changed)
        assertFalse(bucket.checks.pass())
        assertEquals(SyncLoginForm.Field.ENDPOINT, bucket.checks.wanted)
        bucket.fields.forEach { assertNotNull(it.name, bucket.checks.of(it)) }
    }

    @Test
    fun aWrongSyncPasswordIsSaidAtItsField() = TestMain.run {
        val location = SyncLocation.Folder(File(test.folder, "Sync").apply { mkdirs() }.path)
        val create = SyncPasswordForm(model.sync, test.scope, PasswordStep(PasswordStep.Purpose.Create, location, null))
        create.password = "correct horse battery"
        create.repeated = "correct horse"
        assertFalse(create.checks.pass())
        assertEquals(SyncPasswordForm.Field.REPEATED, create.checks.wanted)
        create.repeated = create.password
        val slot = FormSlot()
        slot.open(create)
        create.commit(slot)
        waitUntil("set up") { slot.form == null && !model.sync.busy }

        TestCore("Other").use { other ->
            val there = AppModel(other.core, MemorySettings(), other.scope, other.files, "Other")
            val purpose = PasswordStep.Purpose.Join(com.shellrs.android.sync.JoinReason.FIRST)
            val join = SyncPasswordForm(there.sync, other.scope, PasswordStep(purpose, location, null))
            slot.open(join)
            join.password = "wrong horse battery"
            join.commit(slot)
            waitUntil("refused") { join.checks.of(SyncPasswordForm.Field.PASSWORD) != null && !join.busy }
            assertSame(join, slot.form)
            assertNull(join.trouble)
            join.password = "correct horse battery"
            assertNull(join.checks.of(SyncPasswordForm.Field.PASSWORD))
            join.commit(slot)
            waitUntil("joined") { slot.form == null && !there.sync.busy }
        }
    }

    @Test
    fun aSnippetAndItsCategoryAreSaved() = TestMain.run {
        val category = CategoryForm(model.snippets, CategorySubject.New(null))
        category.save { error("saved without a name") }
        category.name = "Docker"
        category.save {}
        val docker = model.snippets.categories.single()
        val form = SnippetForm(model.snippets, SnippetSubject.New(docker.id))
        assertFalse(form.changed)
        form.name = "ps"
        assertFalse(form.checks.pass())
        assertEquals(SnippetForm.Field.COMMAND, form.checks.wanted)
        form.command = "docker ps"
        form.save {}
        val saved = model.snippets.snippets.single()
        assertEquals(docker.id, saved.category)
        // Taken out of its category, it is in none.
        val edit = SnippetForm(model.snippets, SnippetSubject.Edit(saved))
        edit.category = null
        assertTrue(edit.changed)
        edit.save {}
        assertNull(model.snippets.snippets.single().category)
    }
}
