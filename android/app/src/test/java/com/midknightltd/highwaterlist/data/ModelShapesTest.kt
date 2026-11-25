package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phone models wrap their JSON in a code fence, sometimes with words around it, and answer a bare list where the shape
 * wants an object with one list. The app's own check of an answer's text takes these shapes, and still refuses what
 * breaks the shared schema.
 */
@RunWith(RobolectricTestRunner::class)
class ModelShapesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val line = "55 inch tv, 3 years old, living room"
    private val row = """{"name":"55 inch tv","qty":1,"cat":"electronics","age_years":3,"room":null}"""

    private suspend fun TestScope.check(text: String, passes: Boolean) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        w.core.start()
        Seed.populated(w.core)
        try {
            val c = w.core.checkLineAnswer(line, text)
            if (passes) assertTrue(c.parseOk, c.why) else assertFalse(c.parseOk, "refused")
        } finally { scope.cancel() }
    }

    @Test fun aFence() = runTest { check("```json\n{\"items\":[$row]}\n```", passes = true) }
    @Test fun wordsAroundAFence() = runTest { check("Here are the rows:\n```json\n{\"items\":[$row]}\n```\nDone.", passes = true) }
    @Test fun aBareList() = runTest { check("[$row]", passes = true) }
    @Test fun aBareListInAFence() = runTest { check("```\n[$row]\n```", passes = true) }
    @Test fun aBadValueInAFenceIsRefused() = runTest { check("```json\n{\"items\":[${row.replace("\"qty\":1", "\"qty\":0")}]}\n```", passes = false) }
    @Test fun anExtraFieldInAFenceIsRefused() = runTest { check("```json\n{\"items\":[$row],\"note\":\"x\"}\n```", passes = false) }
}
