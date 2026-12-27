package com.shellrs.android.hosts

import com.shellrs.core.Group
import com.shellrs.core.Host
import com.shellrs.core.TreeDrop
import com.shellrs.core.TreeNode

/**
 * The host tree as the list shows it, built the desktop's way: each level lists its subgroups
 * first, then its hosts; hosts with no group sit at the top beside the top-level groups.
 */
data class HostTree(val branches: List<Branch>, val hosts: List<Host>) {
    data class Branch(val group: Group, val tree: HostTree)

    val isEmpty: Boolean
        get() = branches.isEmpty() && hosts.isEmpty()

    /** The hosts in it, at any depth. */
    val count: Int
        get() = hosts.size + branches.sumOf { it.tree.count }

    /** The hosts by the group they are in, each group named by its path, in the tree's order; those in none last, under `null`. */
    val sections: List<Pair<String?, List<Host>>>
        get() = sections(null)

    private fun sections(path: String?): List<Pair<String?, List<Host>>> = buildList {
        for (branch in branches) {
            addAll(branch.tree.sections(if (path == null) branch.group.name else "$path / ${branch.group.name}"))
        }
        if (hosts.isNotEmpty()) {
            add(path to hosts)
        }
    }

    companion object {
        /**
         * The tree of [groups] and [hosts], each in the store's order. A query keeps the hosts it
         * matches and the groups it matches with all that is in them, and drops the groups left
         * with neither.
         */
        fun of(groups: List<Group>, hosts: List<Host>, query: String = ""): HostTree {
            val query = query.trim().lowercase()
            return level(groups, hosts, query, parent = null, everything = query.isEmpty(), depth = 0)
        }

        private fun level(
            groups: List<Group>,
            hosts: List<Host>,
            query: String,
            parent: ULong?,
            everything: Boolean,
            depth: Int,
        ): HostTree {
            // Deeper than there are groups only with a cycle, which the core never makes: stop
            // rather than recurse forever.
            if (depth > groups.size) {
                return HostTree(emptyList(), emptyList())
            }
            val branches = groups.filter { it.parent == parent }.mapNotNull { group ->
                val matched = everything || group.name.lowercase().contains(query)
                val tree = level(groups, hosts, query, group.id, matched, depth + 1)
                if (matched || !tree.isEmpty) Branch(group, tree) else null
            }
            return HostTree(branches, hosts.filter { it.group == parent && (everything || it.matches(query)) })
        }

        /**
         * Where a row dragged among its siblings from [index] lands at [destination] (the index it
         * ends up at): before the one it now precedes, or after the last. `null` when it stays
         * where it was.
         */
        fun drop(index: Int, destination: Int, siblings: List<TreeNode>): TreeDrop? {
            if (index !in siblings.indices || destination == index || destination !in siblings.indices) {
                return null
            }
            return if (destination > index) {
                TreeDrop.After(siblings[destination])
            } else {
                TreeDrop.Before(siblings[destination])
            }
        }

        /**
         * Groups depth first, each named by its path (`生产 / 数据库`), for the pickers. A group
         * [excluded] is left out with everything in it: a group cannot go into itself.
         */
        fun groupOptions(groups: List<Group>, excluded: ULong? = null): List<GroupOption> {
            val options = mutableListOf<GroupOption>()
            fun add(parent: ULong?, prefix: String, depth: Int) {
                if (depth > groups.size) {
                    return
                }
                for (group in groups) {
                    if (group.parent != parent || group.id == excluded) {
                        continue
                    }
                    val path = if (prefix.isEmpty()) group.name else "$prefix / ${group.name}"
                    options += GroupOption(group.id, path)
                    add(group.id, path, depth + 1)
                }
            }
            add(null, "", 0)
            return options
        }
    }
}

/** A group as a picker lists it. */
data class GroupOption(val id: ULong, val path: String)
