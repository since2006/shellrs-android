package com.shellrs.android.app

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** The words in the resources, for the models and Describe; screens use stringResource. */
interface WordSource {
    fun get(@StringRes id: Int, vararg args: Any): String

    fun count(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

/**
 * Where the models and Describe get their words: the core has none, and a model writes reasons
 * into a terminal or keeps them in its state. The app sets [ResourceWords] when it starts; JVM
 * tests set one that reads res/values.
 */
object Words {
    @Volatile
    lateinit var source: WordSource

    fun get(@StringRes id: Int, vararg args: Any): String = source.get(id, *args)

    /** Words with a number: [count] picks the plural, and is the one argument unless [args] are given. */
    fun count(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        source.count(id, count, *(if (args.isEmpty()) arrayOf(count) else args))
}

/** The app's resources: they follow the system's language, the Application's even after it changes. */
class ResourceWords(private val resources: Resources) : WordSource {
    override fun get(id: Int, vararg args: Any): String = resources.getString(id, *args)

    override fun count(id: Int, count: Int, vararg args: Any): String =
        resources.getQuantityString(id, count, *args)
}
