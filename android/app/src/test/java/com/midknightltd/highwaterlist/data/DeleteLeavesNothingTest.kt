package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Delete my data (spec A 16.A4: "delete that owner's local files"; T34: "the owner store empty"): after it, no file,
 * job, shared copy or id the app owns is left on the device. Only the kit's own stores (the ledger) wait for the kit's
 * deleteDeviceData(), which comes with the next kit update.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteLeavesNothingTest {
    @get:Rule val tmp = TemporaryFolder()

    @BeforeTest fun setUp() = TestShared.install()

    @Test fun deleteMyDataLeavesNoAppFileJobOrId() = runTest {
        val local = tmp.newFolder("nobackup")
        val cache = tmp.newFolder("cache")
        val jobs = FileJobStore(File(local, "local/jobs.json"))
        var cacheCleared = false
        val w = DebugWorld(backgroundScope, deviceStore = FileStore(local), jobStore = jobs, shareDir = cache,
            localCache = com.midknightltd.hybridkit.core.LocalCache { cacheCleared = true })
        w.core.start()
        // A list with a photo and a booklet job: workspace, private, photos/, work/, the queue, a damaged copy.
        assertTrue(w.core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        val room = w.core.workspace.value.rooms.keys.first()
        w.core.addPhoto(ByteArray(64) { 1 }, room)
        w.env.store.putFile("work/job-1/payload.json", "{\"page\":\"policy words\"}".toByteArray())
        jobs.put(CloudJob(id = "job-1", kind = "booklet", status = JobStatus.WAITING, payload = "{\"page\":\"policy words\"}", deviceId = "dev", createdAt = 1, updatedAt = 1))
        File(local, "local/workspace.json.damaged").writeText("{old")
        // An older list kept by "Use my account" (archive/).
        w.env.store.putFile("archive/list-1.json", "{\"claim\":{}}".toByteArray())
        assertEquals(1, w.env.store.archiveCount())
        // Shared copies the app made: a PDF, a saved copy and a camera shot.
        File(cache, "export").mkdirs(); File(cache, "export/claim.pdf").writeText("pdf"); File(cache, "export/highwater-list-copy.json").writeText("{}")
        File(cache, "camera").mkdirs(); File(cache, "camera/shot.jpg").writeText("jpg")
        w.env.prefs.putString("device.id", "d-1")
        w.env.prefs.putString("byte.total", "512")

        assertTrue(w.core.deleteMyData(cloud = false))

        val left = local.walkTopDown().filter { it.isFile }.map { it.relativeTo(local).invariantSeparatorsPath }.toList()
        // The empty workspace and private files the app writes back after the delete are allowed; nothing else.
        val leftBesidesEmpty = left.filter { it != "local/workspace.json" && it != "local/private.json" && it != "local/jobs.json" }
        assertEquals(emptyList(), leftBesidesEmpty, "no app file is left")
        assertEquals(emptyList(), jobs.all(), "no queued job is left")
        assertTrue(!File(local, "local/jobs.json").exists() || !File(local, "local/jobs.json").readText().contains("policy words"), "no job payload is left")
        assertEquals(emptyList(), cache.walkTopDown().filter { it.isFile }.map { it.name }.toList(), "no shared copy is left")
        assertNull(w.env.prefs.getString("device.id"), "the device id goes")
        assertNull(w.env.prefs.getString("byte.total"), "every kit pref goes")
        assertTrue(cacheCleared, "the Firestore offline cache is cleared")
        assertTrue(w.core.workspace.value.claim == null)
    }

    @Test fun aFileJobStoreClearsItsFileAndItsMemory() = runTest {
        val f = File(tmp.newFolder("jobs"), "local/jobs.json")
        val jobs = FileJobStore(f)
        jobs.put(CloudJob(id = "job-1", kind = "booklet", status = JobStatus.WAITING, payload = "{}", deviceId = "dev", createdAt = 1, updatedAt = 1))
        assertTrue(f.exists())
        jobs.clearLocal()
        assertTrue(!f.exists(), "local/jobs.json goes")
        assertEquals(emptyList(), jobs.all())
        assertEquals(emptyList(), FileJobStore(f).all(), "a new start finds nothing")
    }

    @Test fun aStepThatFailsStillDeletesTheListAndReportsFalse() = runTest {
        val local = tmp.newFolder("nobackup2")
        val w = DebugWorld(backgroundScope, deviceStore = FileStore(local),
            localCache = com.midknightltd.hybridkit.core.LocalCache { error("cache busy") })
        w.core.start()
        assertTrue(w.core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        kotlin.test.assertFalse(w.core.deleteMyData(cloud = false))
        assertTrue(w.core.workspace.value.claim == null, "the list still goes")
    }
}
