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
import kotlin.test.assertTrue

/**
 * Spec C R43: the account is deleted from another device while this phone is offline with edits waiting. The phone
 * comes back and Firebase gives it a new anonymous user (no sign out ever ran here). None of the old waiting data goes
 * up under the new user, and the new user sees none of it.
 */
@RunWith(RobolectricTestRunner::class)
class RemoteDeleteTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r43OldWaitingDataIsNeverUploadedUnderANewAnonymousUser() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), signedIn = true)
        try {
            w.core.start()
            Seed.populated(w.core)
            w.core.syncNow() // the list belongs to uid-test in the account
            w.account.acceptWrites = false // offline: the next edit waits
            val edited = w.core.items.first().copy(name = "Old phone edit")
            assertTrue(w.core.saveItem(edited))
            w.core.syncNow()
            assertTrue(w.core.workspace.value.unsynced.isNotEmpty())

            // Deleted elsewhere: this phone's sign in is gone and a new anonymous user arrives on the next start.
            w.account.acceptWrites = true
            w.account.written.clear()
            w.account.signInAs("uid-new-anon")
            w.core.syncNow()

            assertTrue(w.account.written.keys.none { it.startsWith("users/uid-new-anon/") }, "nothing old went up under the new user: ${w.account.written.keys}")
            assertEquals(0, w.core.workspace.value.items.size, "the new user sees none of it")
            assertTrue(w.core.workspace.value.unsynced.isEmpty())
        } finally { scope.cancel() }
    }
}
