package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Every word key a screen asks for, S("key"), is in shared/tables/strings.en.json or labels.json, the files web and
 * iPhone read. A key that is not there would show the key itself on screen. Keys built at run time (with $) are
 * checked where they are listed, not here.
 */
class StringKeysTest {
    @Test
    fun everyScreenKeyIsInTheSharedTables() {
        val words = Json.parseToJsonElement(File(TestShared.dir, "tables/strings.en.json").readText()).jsonObject
        val labels = Json.parseToJsonElement(File(TestShared.dir, "tables/labels.json").readText()).jsonObject
        fun known(key: String): Boolean {
            if (words.containsKey(key)) return true
            val p = key.split('.')
            return p.size == 2 && labels[p[0]]?.jsonObject?.containsKey(p[1]) == true
        }
        val ui = File("src/main/java/com/midknightltd/highwaterlist/ui")
        val call = Regex("""\bS\(\s*"([^"$]+)"""")
        val missing = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().withIndex().flatMap { (n, line) ->
                call.findAll(line).map { it.groupValues[1] }.filterNot(::known).map { "${f.name}:${n + 1} $it" }.toList()
            }
        }.toList()
        assertEquals("screen keys missing from the shared tables", emptyList<String>(), missing)
    }

    /** The tab names come from the table (tab.list and the rest), as on web and iPhone, never typed in the code. */
    @Test
    fun theTabNamesComeFromTheSharedTable() {
        TestShared.install()
        val typed = Regex("""^\s*\w+\(("[^".]+")\)""", RegexOption.MULTILINE).findAll(File("src/main/java/com/midknightltd/highwaterlist/ui/Nav.kt").readText())
            .map { it.value.trim() }.toList()
        assertEquals("tab words typed in Nav.kt", emptyList<String>(), typed)
        assertEquals(listOf("tab.list", "tab.policy", "tab.send", "tab.more").map { S(it) }, MainTab.entries.map { it.title })
    }
}
