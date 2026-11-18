package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.ai.RunRecord
import com.midknightltd.hybridkit.core.Side
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec A 7d, as web all-events.test.ts: the events with no single button (a refused answer, the wait and error lines)
 * log only values the table allows; free text never reaches telemetry.
 */
@RunWith(RobolectricTestRunner::class)
class NoButtonEventsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun DebugWorld.last(name: String) = core.telemetry.events.value.last { it.name == name }.params

    private fun rec(feature: String, reason: String) =
        RunRecord(feature, Side.DEVICE, false, null, reason, null, 10, 0, 1)

    @Test fun aRefusedAnswerLogsCheckRejectWithAListedReason() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.logReject(rec(FeatureIds.F2, "digits"))
        assertEquals(mapOf("feature" to "f2", "reason" to "digits"), w.last("check_reject"))
        w.core.logReject(rec(FeatureIds.F8, "a lamp at 4 dollars"))
        assertEquals(mapOf("feature" to "f8", "reason" to "unknown"), w.last("check_reject"))
    }

    @Test fun aSpentQuotaLogsTheWaitLineAndTheErrorLine() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.logWhy("f2", Why.QUOTA)
        assertEquals(mapOf("feature" to "f2"), w.last("wait_cloud_shown"))
        assertEquals(mapOf("code" to "http_429"), w.last("error_shown"))
        w.core.logWhy("f8", Why.OFFLINE)
        assertEquals(mapOf("code" to "offline"), w.last("error_shown"))
        val n = w.core.telemetry.events.value.size
        w.core.logWhy("f2", null)
        assertEquals(n, w.core.telemetry.events.value.size)
    }
}
