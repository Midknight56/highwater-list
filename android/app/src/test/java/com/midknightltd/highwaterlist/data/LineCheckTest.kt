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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec PA7 batch proof, the part the kit cannot do: each F2 prompt is the app's own (linePrompt) and each answer goes
 * through the app's own checks (the full shared schema, then checkF2), so a CSV row says whether it made a valid row.
 */
@RunWith(RobolectricTestRunner::class)
class LineCheckTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val line = "55 inch tv, 3 years old, living room"

    private suspend fun TestScope.world(block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        w.core.start()
        Seed.populated(w.core)
        try { block(w) } finally { scope.cancel() }
    }

    @Test fun thePromptIsTheAppsOwnFilledF2Prompt() = runTest {
        world { w ->
            val p = w.core.linePrompt(line)
            assertTrue(line in p)
            assertTrue(p.startsWith("You turn one typed line into rows"), "the shared f2_line prompt")
            assertFalse(Regex("\\{[a-z_]+}").containsMatchIn(p), "no slot left unfilled")
        }
    }

    @Test fun aGoodAnswerParsesWithItsFields() = runTest {
        world { w ->
            val c = w.core.checkLineAnswer(line, """{"items":[{"name":"55 inch tv","qty":1,"cat":"electronics","age_years":3,"room":null}]}""")
            assertTrue(c.parseOk, c.why)
            assertEquals("name=55 inch tv;qty=1;cat=electronics;age=3;room=", c.fields)
        }
    }

    @Test fun anAnswerThatIsNotJsonFails() = runTest {
        world { w ->
            val c = w.core.checkLineAnswer(line, "Sure! Here is your TV.")
            assertFalse(c.parseOk)
            assertEquals("the answer must be JSON", c.why)
        }
    }

    @Test fun anAnswerOutsideTheSchemaFails() = runTest {
        world { w ->
            val c = w.core.checkLineAnswer(line, """{"items":[{"name":"55 inch tv","qty":1,"cat":"toys","age_years":3,"room":null}]}""")
            assertFalse(c.parseOk)
            assertTrue(c.why.isNotBlank())
        }
    }

    @Test fun anItemTheLineDoesNotNameFails() = runTest {
        world { w ->
            val c = w.core.checkLineAnswer(line, """{"items":[{"name":"Sofa","qty":2,"cat":"furniture","age_years":null,"room":null}]}""")
            assertFalse(c.parseOk)
        }
    }
}
