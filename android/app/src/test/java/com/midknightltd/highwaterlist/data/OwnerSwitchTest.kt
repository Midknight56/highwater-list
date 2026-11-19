package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec C R26: owner A signs out and owner B signs in on the same phone. B sees none of A's list or private data, and
 * none of A's waiting writes or cloud jobs go up under B. When A signs in again, A's list, data and waiting writes come
 * back and go up under A. Web keeps one store per owner (accounts/<uid>); Android parks A's data under A's user id.
 */
@RunWith(RobolectricTestRunner::class)
class OwnerSwitchTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r26BSeesNoneOfAsListAndAsWaitingWritesNeverGoUpUnderB() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), signedIn = true)
        try {
            w.core.start()
            Seed.populated(w.core)
            w.account.acceptWrites = false // A's next edit cannot reach the cloud: it waits on this phone
            val edited = w.core.items.first().copy(name = "A's private lamp")
            assertTrue(w.core.saveItem(edited))
            w.core.syncNow()
            assertTrue(w.core.workspace.value.unsynced.any { it.endsWith(edited.id) }, "A's edit waits")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x"), page = PersonalPage(insuredName = "Person A", updatedAt = "x")) }
            w.core.queue.enqueue(BOOKLET_JOB, payload = "A's booklet text", id = "job-a")
            val aItems = w.core.workspace.value.items.size

            w.core.signOutAccount()
            w.account.acceptWrites = true
            w.account.signInAs("uid-b")
            w.core.syncNow()

            val ws = w.core.workspace.value
            assertNull(ws.claim, "B sees no claim of A's")
            assertEquals(0, ws.items.size, "B sees no item of A's")
            assertTrue(ws.unsynced.isEmpty(), "no waiting write of A's")
            assertNull(w.core.privateData.value.page, "no personal page of A's")
            assertNull(w.core.privateData.value.consent?.adult, "no consent answers of A's")
            assertTrue(w.env.jobStore.all().isEmpty(), "no cloud job of A's")
            assertTrue(w.account.written.keys.none { it.startsWith("users/uid-b/") }, "nothing of A's went up under B: ${w.account.written.keys}")

            w.core.signOutAccount()
            w.account.signInAs("uid-test")
            w.core.syncNow()
            assertEquals(aItems, w.core.workspace.value.items.size, "A's list comes back")
            assertEquals("A's private lamp", w.core.workspace.value.items.getValue(edited.id).name)
            assertEquals("Person A", w.core.privateData.value.page?.insuredName)
            assertEquals(listOf("job-a"), w.env.jobStore.all().map { it.id })
            assertTrue(w.account.written.keys.any { it.startsWith("users/uid-test/") && it.endsWith(edited.id) }, "A's waiting edit goes up under A")
            assertTrue(w.core.workspace.value.unsynced.isEmpty())
        } finally { scope.cancel() }
    }
}
