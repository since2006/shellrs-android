package com.shellrs.android.hosts

import com.shellrs.core.Group
import com.shellrs.core.Host
import com.shellrs.core.HostAuth
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostRoute
import com.shellrs.core.TreeDrop
import com.shellrs.core.TreeNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tree as the desktop builds it. */
class HostTreeTest {
    private val groups = listOf(
        group(1u, "生产"),
        group(2u, "数据库", parent = 1u),
        group(3u, "测试"),
    )
    private val hosts = listOf(
        host(1u, "web", group = 1u),
        host(2u, "db", group = 2u, address = "10.0.0.2"),
        host(3u, "laptop"),
        host(4u, "ci", group = 3u, user = "deploy"),
    )

    @Test
    fun subgroupsComeFirstThenHosts() {
        assertEquals(
            listOf("生产", "  数据库", "    db", "  web", "测试", "  ci", "laptop"),
            outline(HostTree.of(groups, hosts)),
        )
    }

    @Test
    fun aQueryKeepsWhatItFindsAndTheGroupsAboveIt() {
        // A host deep in the tree, by name, address or user, ignoring case.
        assertEquals(listOf("生产", "  数据库", "    db"), outline(HostTree.of(groups, hosts, " DB ")))
        assertEquals(listOf("生产", "  数据库", "    db"), outline(HostTree.of(groups, hosts, "10.0.0.2")))
        assertEquals(listOf("测试", "  ci"), outline(HostTree.of(groups, hosts, "deploy")))
        // A group, with all that is in it.
        assertEquals(listOf("生产", "  数据库", "    db", "  web"), outline(HostTree.of(groups, hosts, "生产")))
        // Only a host at the top: no group stays.
        assertEquals(listOf("laptop"), outline(HostTree.of(groups, hosts, "lap")))
        assertTrue(HostTree.of(groups, hosts, "nothing").isEmpty)
    }

    @Test
    fun aGroupCountsTheHostsAtAnyDepth() {
        val tree = HostTree.of(groups, hosts)
        assertEquals(4, tree.count)
        assertEquals(listOf("生产" to 2, "测试" to 1), tree.branches.map { it.group.name to it.tree.count })
    }

    /** As the choice of 状态's hosts lists them. */
    @Test
    fun theSectionsNameEachGroupByItsPath() {
        fun sections(query: String = "") = HostTree.of(groups, hosts, query).sections.map { (path, hosts) -> path to hosts.map { it.name } }
        assertEquals(
            listOf("生产 / 数据库" to listOf("db"), "生产" to listOf("web"), "测试" to listOf("ci"), null to listOf("laptop")),
            sections(),
        )
        assertEquals(listOf("生产 / 数据库" to listOf("db")), sections("10.0.0.2"))
        assertEquals(emptyList<Any>(), sections("nothing"))
    }

    @Test
    fun aRowTooDeepToGoFurtherInNamesTheGroupItIsIn() {
        val deep = (1u..6u).map { group(it.toULong(), "g$it", parent = (it - 1u).toULong().takeIf { id -> id > 0u }) }
        val tree = HostTree.of(deep, listOf(host(1u, "web", group = 6u)))
        val rows = TreeRow.of(tree, { true })
        assertEquals(
            listOf("g1", "g2", "g3", "g4", "g4 / g5", "g5 / g6"),
            rows.filterIsInstance<TreeRow.OfGroup>().map { it.name },
        )
        assertEquals("a group folded has none under it", listOf("g1", "g2"), TreeRow.of(tree, { it.id == 1uL }).map { (it as TreeRow.OfGroup).name })
    }

    @Test
    fun aDragLandsBeforeTheRowItNowPrecedesOrAfterTheOneItFollows() {
        val siblings = listOf(TreeNode.Host(1u), TreeNode.Host(2u), TreeNode.Host(3u))
        // Dropped where it was, or nowhere.
        assertNull(HostTree.drop(0, 0, siblings))
        assertNull(HostTree.drop(0, 3, siblings))
        assertNull(HostTree.drop(-1, 0, siblings))
        // Up: before the one now after it.
        assertEquals(TreeDrop.Before(TreeNode.Host(1u)), HostTree.drop(2, 0, siblings))
        assertEquals(TreeDrop.Before(TreeNode.Host(2u)), HostTree.drop(2, 1, siblings))
        // Down: after the one now before it.
        assertEquals(TreeDrop.After(TreeNode.Host(2u)), HostTree.drop(0, 1, siblings))
        assertEquals(TreeDrop.After(TreeNode.Host(3u)), HostTree.drop(0, 2, siblings))
    }

    @Test
    fun groupPickersListPathsAndLeaveAGroupOutOfItself() {
        assertEquals(listOf("生产", "生产 / 数据库", "测试"), HostTree.groupOptions(groups).map { it.path })
        assertEquals(listOf("测试"), HostTree.groupOptions(groups, excluded = 1u).map { it.path })
    }

    @Test
    fun aCycleStopsRatherThanRecursingForever() {
        val cycle = listOf(group(1u, "a", parent = 2u), group(2u, "b", parent = 1u))
        assertTrue(HostTree.of(cycle, emptyList()).isEmpty)
        assertTrue(HostTree.groupOptions(cycle).isEmpty())
    }
}

/** The tree as text, a level indented two spaces. */
private fun outline(tree: HostTree, depth: Int = 0): List<String> {
    val indent = "  ".repeat(depth)
    return tree.branches.flatMap { listOf(indent + it.group.name) + outline(it.tree, depth + 1) } +
        tree.hosts.map { indent + it.name }
}

private fun group(id: ULong, name: String, parent: ULong? = null) = Group(id, name, parent, false)

private fun host(id: ULong, name: String, group: ULong? = null, address: String = "10.0.0.1", user: String = "root") =
    Host(
        id = id, publicId = "host-$id", name = name, protocol = HostProtocol.Ssh, address = address, port = 22u,
        user = user, auth = HostAuth.Password, route = HostRoute.Direct, group = group, notes = "", os = null,
        markColor = 0u,
    )
