package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.ai.EngineReply
import com.midknightltd.hybridkit.ai.InstanceSpec
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.KitSchema
import com.midknightltd.hybridkit.ai.ModelEngine
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
 * A phone model's typed answer is an object with no text (Pixel, 25 Nov 2026: "Couch, 3 years old" came back as a good
 * object and an empty text; the app checked the empty text and refused it: "Could not read that line"). The schema
 * check reads the object then, and still refuses an object that breaks the schema.
 */
@RunWith(RobolectricTestRunner::class)
class PhoneObjectAnswerTest {
    @BeforeTest fun setUp() = TestShared.install()

    /** As the phone: the typed answer, with no text. */
    internal class PhoneEngine(private val inner: ModelEngine) : ModelEngine by inner {
        override suspend fun <T : Any> generateObject(spec: InstanceSpec, prompt: KitPrompt, schema: KitSchema<T>): EngineReply<T> =
            inner.generateObject(spec, prompt, schema).let { EngineReply(it.value, "", it.side, it.deviceModelName) }
    }

    private suspend fun TestScope.phone(feature: String, answer: String, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true),
            answers = listOf(FakeAnswer(feature, side = "ON_DEVICE", text = answer)), wrapEngine = { PhoneEngine(it) })
        w.core.start()
        try { block(w) } finally { scope.cancel() }
    }

    private fun picture() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    @Test fun theTypedLineIsRead() = runTest {
        phone(FeatureIds.F2, """{"items":[{"name":"Couch","qty":1,"cat":"furniture","age_years":3,"room":null}]}""") { w ->
            val out = w.core.readLine("Couch 3 years old 1200 dollars")
            assertFalse(out.plain, "not the plain row: ${out.why}")
            assertEquals(listOf("Couch"), out.rows.map { it.name })
        }
    }

    @Test fun thePhotoIsRead() = runTest {
        phone(FeatureIds.F1, """{"items":[{"name":"kettle","qty":1,"cat":"kitchenware"}]}""") { w ->
            assertEquals(listOf("kettle"), w.core.readPhoto(picture(), 64, "kitchen").rows.map { it.name })
        }
    }

    @Test fun thePolicyPageIsRead() = runTest {
        phone(FeatureIds.F5, """{"insured_name":"Sam Lee","address":null,"policy_number":"HL22017","contents_limit_text":"50,000","deductible_text":null,"period_start":null,"period_end":null}""") { w ->
            assertEquals("HL22017", w.core.readPage(picture(), 64)?.form?.policy_number)
        }
    }

    @Test fun anObjectThatBreaksTheSchemaIsStillRefused() = runTest {
        phone(FeatureIds.F2, """{"items":[{"name":"Couch","qty":0,"cat":"furniture","age_years":null,"room":null}]}""") { w ->
            val out = w.core.readLine("Couch")
            assertTrue(out.plain, "the plain row")
            assertEquals(listOf("schema", "schema"), w.env.ledgerStore.all().filter { it.feature == FeatureIds.F2 && !it.ok }.map { it.rejectReason })
        }
    }
}
