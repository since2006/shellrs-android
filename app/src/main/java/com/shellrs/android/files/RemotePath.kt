package com.shellrs.android.files

import com.shellrs.android.R
import com.shellrs.android.app.Words
import java.text.Collator

/** Remote paths, which are always `/`-separated. */
object RemotePath {
    /** [name] in [folder]. */
    fun join(folder: String, name: String): String = if (folder.endsWith("/")) folder + name else "$folder/$name"

    /** The last part of [path]. */
    fun name(path: String): String {
        val trimmed = if (path.length > 1 && path.endsWith("/")) path.dropLast(1) else path
        return trimmed.split('/').lastOrNull { it.isNotEmpty() } ?: trimmed
    }

    /** The folder [path] is in: 「/home/me」 gives 「/home」, 「/etc」 gives 「/」. */
    fun parent(path: String): String = ancestors(path).dropLast(1).lastOrNull() ?: "/"

    /** [paths] by the folder each is in, in the order they come. */
    fun byFolder(paths: List<String>): List<Pair<String, List<String>>> = paths.groupBy(::parent).toList()

    /** The folders from the top down to [path], without `/` itself: 「/home/me」 gives 「/home」, 「/home/me」. */
    fun ancestors(path: String): List<String> {
        var current = ""
        return path.split('/').filter { it.isNotEmpty() }.map { part ->
            current += "/$part"
            current
        }
    }
}

/** What is wrong with a name typed for a remote file, as the desktop says it. */
object FileName {
    fun problem(name: String, existing: Collection<String>): String? = when {
        name.isEmpty() -> Words.get(R.string.file_name_empty)
        name == "." || name == ".." -> Words.get(R.string.file_name_dots)
        name.contains('/') -> Words.get(R.string.file_name_slash)
        name in existing -> Words.get(R.string.file_name_taken, name)
        else -> null
    }
}

/** Names as Finder and the desktop's file lists sort them: numbers in a name by their value, letters ignoring case. */
object NaturalOrder : Comparator<String> {
    private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val digits = a[i].isDigit() && b[j].isDigit()
            val endA = run(a, i, digits)
            val endB = run(b, j, digits)
            val partA = a.substring(i, endA)
            val partB = b.substring(j, endB)
            val order = if (digits) {
                val numberA = partA.trimStart('0')
                val numberB = partB.trimStart('0')
                if (numberA.length != numberB.length) numberA.length - numberB.length else numberA.compareTo(numberB)
            } else {
                collator.compare(partA, partB)
            }
            if (order != 0) {
                return order
            }
            i = endA
            j = endB
        }
        val rest = (a.length - i).compareTo(b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }

    /** Where the digits, or what is not digits, that start at [start] end. */
    private fun run(text: String, start: Int, digits: Boolean): Int {
        var end = start
        while (end < text.length && text[end].isDigit() == digits) {
            end++
        }
        return end
    }
}
