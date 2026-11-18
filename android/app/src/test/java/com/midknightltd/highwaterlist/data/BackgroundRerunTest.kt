package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Spec A 11 and E-A: ErrorCode.BACKGROUND_USE_BLOCKED ("inference is permitted only when the app is the top
 * foreground application") runs the call again when the app is back in front, instead of giving a plain row.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundRerunTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aCallBlockedInTheBackgroundRunsAgainWhenTheAppIsBackInFront() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope,
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
            answers = listOf(
                FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "background", times = 1),
                FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", text = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}"""),
            ),
            online = false,
        )
        try {
            w.core.start()
            w.core.inFront.value = false
            val job = async { w.core.readLine("sofa") }
            advanceUntilIdle()
            assertFalse(job.isCompleted, "the call waits while the app is in the background")
            assertEquals(1, w.engine.calls.size)
            w.core.inFront.value = true
            val out = job.await()
            assertEquals(Side.DEVICE, out.side, "the rerun answers on the phone")
            assertFalse(out.plain)
            assertEquals(2, w.engine.calls.size)
        } finally { scope.cancel() }
    }
}
