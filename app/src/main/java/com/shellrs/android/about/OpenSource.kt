package com.shellrs.android.about

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The open-source code the app ships and its licenses, for 开源许可. Two lists make it: what Gradle
 * builds in, as the AboutLibraries plugin writes it (res/raw/aboutlibraries.json), and what Gradle
 * does not know of, the core's crates, Termux's terminal and the system icons, as
 * scripts/licenses.py writes it (assets/licenses.json). The plugin, which fetches nothing while
 * building, names the licenses without their texts: those are the standard texts in
 * assets/license-texts, as for a crate that ships none.
 */
class OpenSource(val packages: List<Package>) {
    class Package(
        val name: String,
        val version: String,
        /** An SPDX expression: the license taken, or all a package is under at once. */
        val license: String,
        /** Its website or repository; empty if it names none. */
        val url: String,
        val texts: List<String>,
    ) {
        val id: String get() = "$name $version"

        /** Its name and version, as a title. */
        val title: String get() = if (version.isEmpty()) name else "$name $version"
    }

    /** Those whose name or license has the words typed in it. */
    fun search(words: String): List<Package> {
        val typed = words.trim()
        if (typed.isEmpty()) {
            return packages
        }
        return packages.filter { it.name.contains(typed, ignoreCase = true) || it.license.contains(typed, ignoreCase = true) }
    }

    companion object {
        /** licenses.py's list and the plugin's, as one; [standard] is a license's standard text by its SPDX id. */
        fun of(own: String, gradle: String, standard: (String) -> String?): OpenSource = OpenSource(
            (own(own) + gradle(gradle, standard)).sortedWith(compareBy({ it.name.lowercase() }, { it.version })),
        )

        private fun own(json: String): List<Package> {
            val list = Json.parseToJsonElement(json).jsonObject
            val texts = list.getValue("texts").jsonObject
            return list.getValue("packages").jsonArray.map { element ->
                val entry = element.jsonObject
                fun field(name: String) = entry.getValue(name).jsonPrimitive.content
                Package(
                    name = field("name"),
                    version = field("version"),
                    license = field("license"),
                    url = field("url"),
                    texts = entry.getValue("texts").jsonArray.map { texts.getValue(it.jsonPrimitive.content).jsonPrimitive.content },
                )
            }
        }

        /**
         * A Gradle dependency by its coordinates, from the plugin's list: its libraries, each naming
         * keys into its licenses. A POM that names several licenses lets one choose ("it is assumed
         * that the user can select any of them", says Maven's), as JNA's LGPL or Apache: the one
         * taken as licenses.py takes it from a choice. (The plugin's own reader, aboutlibraries-core,
         * reads with org.json, which the JVM tests have no working copy of.)
         */
        private fun gradle(json: String, standard: (String) -> String?): List<Package> {
            val list = Json.parseToJsonElement(json).jsonObject
            val licenses = list.getValue("licenses").jsonObject
            return list.getValue("libraries").jsonArray.map { element ->
                val library = element.jsonObject
                val license = library.getValue("licenses").jsonArray
                    .map { licenses.getValue(it.jsonPrimitive.content).jsonObject }
                    .minByOrNull { license -> PREFERRED.indexOf(license.text("spdxId")).takeIf { it >= 0 } ?: PREFERRED.size }
                val spdx = license.text("spdxId")
                Package(
                    name = library.text("uniqueId").orEmpty(),
                    version = library.text("artifactVersion").orEmpty(),
                    license = (spdx ?: license.text("name")).orEmpty(),
                    url = (library.text("website") ?: (library["scm"] as? JsonObject).text("url")).orEmpty(),
                    texts = listOfNotNull(spdx?.let(standard)),
                )
            }
        }

        /** The license taken from a choice, the first that is offered: as scripts/licenses.py's. */
        private val PREFERRED = listOf(
            "MIT", "Apache-2.0", "BSD-3-Clause", "BSD-2-Clause", "ISC", "Zlib",
            "Unicode-3.0", "MPL-2.0", "MIT-0", "0BSD", "BSL-1.0", "CC0-1.0", "Unlicense",
        )
    }
}

/** A field's text; null if it has none. */
private fun JsonObject?.text(name: String): String? = (this?.get(name) as? JsonPrimitive)?.contentOrNull
