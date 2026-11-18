package com.midknightltd.highwaterlist.data

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A saved file that cannot be read is never written over (lane B found this in Signed First Android): the app keeps a
 * copy beside it, reports the problem, and refuses every save to that file, so the empty list it shows can never
 * replace the person's records.
 */
class DamagedFileTest {
    @get:Rule val tmp = TemporaryFolder()

    @org.junit.Before fun setUp() { com.midknightltd.highwaterlist.logic.TestShared.install() }

    private fun plant(name: String, text: String): File {
        val f = File(tmp.root, "local/$name")
        f.parentFile.mkdirs()
        f.writeText(text)
        return f
    }

    @Test fun aDamagedListIsKeptCopiedAndNeverWrittenOver() {
        val damaged = "{\"claim\": {\"id\": \"c\", broken"
        val f = plant("workspace.json", damaged)
        val store = FileStore(tmp.root)
        val ws = store.loadWorkspace()
        assertTrue(ws.items.isEmpty())
        assertEquals("workspace", store.loadProblem, "the store reports which file could not be read")
        assertEquals(damaged, File(tmp.root, "local/workspace.json.damaged").readText(), "a copy is kept beside it before anything else")
        assertFailsWith<IllegalStateException> { store.saveWorkspace(Workspace()) }
        assertEquals(damaged, f.readText(), "the damaged file is not written over")
    }

    @Test fun aDamagedPrivateFileIsKeptToo() {
        val damaged = "not json"
        val f = plant("private.json", damaged)
        val store = FileStore(tmp.root)
        store.loadPrivate()
        assertEquals("private", store.loadProblem)
        assertFailsWith<IllegalStateException> { store.savePrivate(PrivateData()) }
        assertEquals(damaged, f.readText())
        assertEquals(damaged, File(tmp.root, "local/private.json.damaged").readText())
    }

    @Test fun anOlderCopyIsNotReplaced() {
        plant("workspace.json.damaged", "first")
        plant("workspace.json", "second, also broken")
        val store = FileStore(tmp.root)
        store.loadWorkspace()
        assertEquals("first", File(tmp.root, "local/workspace.json.damaged").readText())
        assertTrue(File(tmp.root, "local").listFiles()!!.any { it.name.startsWith("workspace.json.damaged-") && it.readText() == "second, also broken" })
    }

    @Test fun noFileAndAGoodFileAreNotProblems() {
        val store = FileStore(tmp.root)
        store.loadWorkspace(); store.loadPrivate()
        assertNull(store.loadProblem)
        store.saveWorkspace(Workspace())
        val again = FileStore(tmp.root)
        again.loadWorkspace()
        assertNull(again.loadProblem)
        again.saveWorkspace(Workspace())
    }

    @Test fun theCoreShowsTheProblemAndSavesNothing() {
        val damaged = "{broken"
        val f = plant("workspace.json", damaged)
        val store = FileStore(tmp.root)
        val w = com.midknightltd.highwaterlist.debug.DebugWorld(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), deviceStore = store)
        val core = w.core
        assertEquals("workspace", core.loadProblem.value)
        assertEquals(false, core.save({ it }, "claim/c"), "save refuses while the list could not load")
        assertEquals(false, core.savePrivate { it })
        assertEquals(damaged, f.readText())
        // Try again after the file is fixed (for example restored by hand): the list loads and saves work again.
        f.writeText(StoreJson.encodeToString(Workspace.serializer(), Workspace()))
        core.reload()
        assertNull(core.loadProblem.value)
        assertTrue(core.save({ it }, "claim/c"))
    }
}
