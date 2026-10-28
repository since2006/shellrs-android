package com.shellrs.android.hosts

import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.contains
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingGroup
import com.shellrs.android.draft
import com.shellrs.core.Dependents
import com.shellrs.core.GroupDraft
import com.shellrs.core.HostProblem
import com.shellrs.core.HostProxy
import com.shellrs.core.HostRoute
import com.shellrs.core.ProxyKind
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreException
import com.shellrs.core.TreeNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

class HostsModelTest {
    private val test = TestCore()
    private val hosts = TestMain.run { HostsModel(test.core.store(), test.scope) }

    @After
    fun tearDown() = test.close()

    @Test
    fun savesAHostWithItsPasswordInTheKeychainOnly() = TestMain.run {
        val password = "s3cret-${UUID.randomUUID()}"
        val id = hosts.save(null, draft(name = "Web", address = "web.example.com"), SecretChange.Set(password))

        assertEquals(listOf(id), hosts.hosts.map { it.id })
        assertEquals("Web", hosts.hosts.first().title)
        assertTrue(password in test.keychain.all.values)
        assertEquals(password, hosts.savedSecret(SavedSecret.HostPassword(id)))
        assertFalse("a password in the data folder", test.storedBytes().contains(password.toByteArray()))
    }

    @Test
    fun editsAndDeletes() = TestMain.run {
        val id = hosts.save(null, draft(address = "db.example.com"), SecretChange.Set("pw"))
        assertEquals("db.example.com", hosts.hosts.first().title)

        hosts.save(id, draft(name = "DB", address = "db.example.com", port = 2222), SecretChange.Clear)
        assertEquals("DB", hosts.hosts.first().title)
        assertEquals("root@db.example.com:2222", hosts.hosts.first().subtitle)
        assertNull(hosts.savedSecret(SavedSecret.HostPassword(id)))

        hosts.delete(hosts.hosts[0])
        assertTrue(hosts.hosts.isEmpty())
    }

    @Test
    fun aHostWithoutAnAddressIsNotSaved() = TestMain.run {
        try {
            hosts.save(null, draft(address = " "), SecretChange.Keep)
            fail("saved")
        } catch (e: StoreException) {
            assertEquals(Describe.host(HostProblem.ADDRESS), Describe.store(e))
        }
        assertTrue(hosts.hosts.isEmpty())
    }

    @Test
    fun aCopyIsNamedAsTheDesktopNamesIt() = TestMain.run {
        val id = hosts.save(null, draft(name = "web"), SecretChange.Keep)
        val copy = hosts.duplicate(hosts.host(id)!!)
        assertEquals(listOf(id, copy), hosts.hosts.map { it.id })
        assertEquals("web 副本", hosts.host(copy)?.name)
    }

    @Test
    fun groupsNestAndGoWithAllThatIsInThem() = TestMain.run {
        val production = hosts.saveGroup(null, GroupDraft("生产", null))
        val databases = hosts.saveGroup(null, GroupDraft("数据库", production))
        val db = hosts.save(null, draft(name = "db", group = databases), SecretChange.Keep)
        // A host outside that jumps through the one inside.
        hosts.save(null, draft(name = "app", route = HostRoute.Jump(listOf(db))), SecretChange.Keep)

        assertEquals(listOf("生产", "生产 / 数据库"), HostTree.groupOptions(hosts.groups).map { it.path })
        // A group cannot go into a group in it.
        try {
            hosts.saveGroup(production, GroupDraft("生产", databases))
            fail("moved into itself")
        } catch (e: StoreException) {
            assertEquals(Describe.store(StoreException.GroupIntoItself()), Describe.store(e))
        }

        val dependents = hosts.dependents(TreeNode.Group(production))
        assertEquals(Dependents(hosts = 1u, subgroups = 1u, forwards = 0u, jumpUsers = 1u), dependents)
        assertEquals(
            "将同时删除其中的 1 台主机和 1 个子分组。分组外有 1 台主机经由这些主机跳转，删除后要重新选择跳板主机才能连接。",
            Describe.deletingGroup(dependents),
        )
        hosts.delete(hosts.group(production)!!)
        assertTrue(hosts.groups.isEmpty())
        assertEquals(listOf("app"), hosts.hosts.map { it.name })
        // Its route keeps the place of the host deleted, empty.
        assertEquals(HostRoute.Jump(listOf(null)), hosts.hosts.first().route)
    }

    @Test
    fun aDragOrdersHostsAmongTheirSiblings() = TestMain.run {
        for (name in listOf("a", "b", "c")) {
            hosts.save(null, draft(name = name), SecretChange.Keep)
        }
        val tree = HostTree.of(hosts.groups, hosts.hosts)
        val siblings = tree.hosts.map { TreeNode.Host(it.id) }
        val drop = HostTree.drop(2, 0, siblings)
        assertNotNull(drop)
        assertTrue(hosts.move(siblings[2], drop!!))
        assertEquals(listOf("c", "a", "b"), hosts.hosts.map { it.name })
    }

    @Test
    fun aDragDownLandsAfterTheRowItNowFollows() = TestMain.run {
        for (name in listOf("a", "b", "c")) {
            hosts.save(null, draft(name = name), SecretChange.Keep)
        }
        val siblings = hosts.hosts.map { TreeNode.Host(it.id) }
        assertTrue(hosts.move(siblings[0], HostTree.drop(0, 1, siblings)!!))
        assertEquals(listOf("b", "a", "c"), hosts.hosts.map { it.name })
    }

    @Test
    fun aGroupOpensAndClosesAsTheCoreKeepsIt() = TestMain.run {
        val id = hosts.saveGroup(null, GroupDraft("生产", null))
        val group = hosts.group(id)!!
        hosts.setExpanded(group, !group.expanded)
        assertEquals(!group.expanded, hosts.group(id)?.expanded)
        assertEquals(!group.expanded, test.core.store().groups().first().expanded)
    }

    @Test
    fun aHostCannotJumpThroughItself() = TestMain.run {
        val id = hosts.save(null, draft(name = "a"), SecretChange.Keep)
        try {
            hosts.save(id, draft(name = "a", route = HostRoute.Jump(listOf(id))), SecretChange.Keep)
            fail("jumps through itself")
        } catch (e: StoreException) {
            assertEquals(Describe.store(StoreException.JumpThroughItself()), Describe.store(e))
        }
    }

    @Test
    fun aProxyPasswordIsKeptInTheKeychainOnly() = TestMain.run {
        val password = "proxy-${UUID.randomUUID()}"
        val proxy = HostProxy(ProxyKind.SOCKS5, "127.0.0.1", 1080u, "me")
        val id = hosts.save(null, draft(route = HostRoute.Proxy(proxy)), SecretChange.Keep, SecretChange.Set(password))

        assertEquals(HostRoute.Proxy(proxy), hosts.host(id)?.route)
        assertEquals(password, hosts.savedSecret(SavedSecret.ProxyPassword(id)))
        assertFalse("a password in the data folder", test.storedBytes().contains(password.toByteArray()))
    }
}
