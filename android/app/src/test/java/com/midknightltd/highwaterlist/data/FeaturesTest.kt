package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.builtinBody
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each model call runs the real Android code on the shared fixtures in shared/fixtures/ai (the same cases web runs). */
@RunWith(RobolectricTestRunner::class)
class FeaturesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun answers(fx: String, feature: String): List<FakeAnswer> =
        TestShared.fixture("ai/$fx.json").getValue("answers").jsonArray.map {
            val o = it.jsonObject
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            FakeAnswer(
                feature = feature,
                side = when (s("source")) { "device" -> "ON_DEVICE"; "cloud" -> "IN_CLOUD"; else -> null },
                text = s("text"),
                error = s("error"),
                times = 1,
            )
        }

    private suspend fun TestScope.world(
        answers: List<FakeAnswer>,
        device: Boolean = true,
        cloud: Boolean = false,
        granted: List<String> = emptyList(),
        sheet: Decision = Decision.NOT_NOW,
        block: suspend (DebugWorld) -> Unit,
    ) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope,
            device = FakeDeviceControl(if (device) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = device),
            answers = answers,
        )
        w.core.start()
        if (cloud) {
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = granted, updatedAt = "x")) }
        }
        w.core.whatGoesUp.presenter = PreviewPresenter { sheet }
        try { block(w) } finally { scope.cancel() }
    }

    private fun calls(w: DebugWorld, feature: String) = w.engine.calls.count { it.spec.feature == feature }

    @Test fun theInAppDefaultsMatchTheRemoteConfigTemplate() {
        val t = Json.parseToJsonElement(File(TestShared.dir, "../firebase/remoteconfig.template.json").readText()).jsonObject
        val want = t.getValue("parameters").jsonObject.mapValues { (_, v) -> v.jsonObject.getValue("defaultValue").jsonObject.getValue("value").jsonPrimitive.content }
        assertEquals(want, Core.remoteDefaults)
    }

    @Test fun f2TheLineBecomesItsRows() = runTest {
        world(answers("f2_good", FeatureIds.F2)) { w ->
            val out = w.core.readLine("microwave 2 years, 2 bar stools")
            assertFalse(out.plain)
            assertEquals(Side.DEVICE, out.side)
            assertEquals(listOf(Triple("microwave", 1L, 2), Triple("bar stool", 2L, null)), out.rows.map { Triple(it.name, it.qty, it.age_years) })
        }
    }

    @Test fun f2AnInventedRowIsLeftOutAndShownWithItsReason() = runTest {
        world(answers("t18_invented_item", FeatureIds.F2)) { w ->
            val out = w.core.readLine("2 bar stools")
            assertEquals(listOf("bar stool"), out.rows.map { it.name })
            assertEquals(listOf("dining table" to "name"), out.left.map { it.name to it.why })
        }
    }

    @Test fun f2AnAnswerThatBreaksTheSchemaIsRefusedWholeThenThePlainRow() = runTest {
        val eleven = (1..11).joinToString(",", "{\"items\":[", "]}") { "{\"name\":\"chair\",\"qty\":1,\"cat\":\"furniture\",\"age_years\":null,\"room\":null}" }
        world(listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", text = eleven))) { w ->
            val out = w.core.readLine("chair")
            assertTrue(out.plain)
            assertEquals(Why.CHECKS, out.why)
            assertEquals(2, calls(w, FeatureIds.F2))
            assertTrue(w.engine.calls.last().prompt.contains("/items"))
        }
    }

    @Test fun f2WithNoModelAndTheCloudClosedMakesNoCall() = runTest {
        world(emptyList(), device = false) { w ->
            val out = w.core.readLine("chair")
            assertTrue(out.plain)
            assertEquals(Why.CLOSED, out.why)
            assertEquals(0, w.engine.calls.size)
        }
    }

    @Test fun theCloudAsksFirstAndANotNowSendsNothing() = runTest {
        world(answers("f2_good", FeatureIds.F2), device = false, cloud = true, sheet = Decision.NOT_NOW) { w ->
            assertEquals(Why.DECLINED, w.core.readLine("microwave 2 years, 2 bar stools").why)
            assertEquals(0, w.engine.calls.size)
        }
    }

    @Test fun theCloudAnswersAfterASendAndTheSheetShowsAgainNextTime() = runTest {
        val cloudAnswer = answers("f2_good", FeatureIds.F2).map { it.copy(side = "IN_CLOUD") }
        world(cloudAnswer, device = false, cloud = true, sheet = Decision.SEND) { w ->
            val out = w.core.readLine("microwave 2 years, 2 bar stools")
            assertEquals(Side.CLOUD, out.side)
            assertEquals(2, out.rows.size)
            assertTrue(FeatureIds.F2 !in w.core.consent.textFeatures, "a plain Send is not a standing yes (web: only Do not ask again keeps it)")
        }
    }

    @Test fun doNotAskAgainKeepsTheYesForThatFeatureOnly() = runTest {
        world(emptyList(), device = false, cloud = true) { w ->
            w.core.grantText(FeatureIds.F2)
            assertTrue(FeatureIds.F2 in w.core.consent.textFeatures)
            assertTrue(FeatureIds.F8 !in w.core.consent.textFeatures)
        }
    }

    @Test fun f3TheNoteIsOneSentence() = runTest {
        world(answers("f3_good", FeatureIds.F3)) { w ->
            val item = Item(id = "i", roomId = "r", name = "sofa", damageState = "damaged", createdAt = "x", updatedAt = "x")
            val out = w.core.writeNote(item, "wet, swollen, smells of mould")
            assertEquals("The sofa got wet, swelled and now smells of mould.", out.text)
            assertEquals(Side.DEVICE, out.side)
        }
    }

    @Test fun f3ANoteWithNewNumbersKeepsThePersonsWords() = runTest {
        world(answers("t24_note_digits", FeatureIds.F3)) { w ->
            val item = Item(id = "i", roomId = "r", name = "sofa", damageState = "damaged", createdAt = "x", updatedAt = "x")
            val out = w.core.writeNote(item, "wet, swollen")
            assertEquals("wet, swollen", out.text)
            assertNull(out.side)
        }
    }

    @Test fun f6TheCheckedOpeningPrecedesTheFullStandardLetter() = runTest {
        val opening = "Please help me with my claim after the hurricane."
        val input = LetterIn("hurricane", listOf("advance"), hasEstimates = true, hasOverLimit = false)
        val body = builtinBody(Shared.text("tables/letter_builtin.txt"), true, input.asks)
        world(listOf(FakeAnswer(FeatureIds.F6, side = "ON_DEVICE", text = opening))) { w ->
            val out = w.core.writeLetter(input)
            assertFalse(out.builtin)
            assertEquals(Side.DEVICE, out.side)
            assertEquals("$opening\n\n$body", out.body)
        }
    }

    @Test fun f6ALetterWithDigitsFallsBackToTheBuiltInLetter() = runTest {
        world(answers("t23_letter_digits", FeatureIds.F6)) { w ->
            val out = w.core.writeLetter(LetterIn("a hurricane", emptyList(), hasEstimates = false, hasOverLimit = false))
            assertTrue(out.builtin)
            assertEquals(2, calls(w, FeatureIds.F6))
        }
    }

    @Test fun f7TheSuggestionsComeFirstWithNoRepeats() = runTest {
        world(answers("t25_reminders", FeatureIds.F7)) { w ->
            val room = Room(id = "r", name = "Bathroom", kind = "bathroom", createdAt = "x", updatedAt = "x")
            val out = w.core.whatElse(room, listOf("towels"), emptyList())
            assertEquals("bath mat", out.pills.first().name)
            assertTrue(out.pills.size >= 3)
            assertEquals(out.pills.size, out.pills.map { it.name.lowercase() }.toSet().size)
        }
    }

    @Test fun f8TheRangesComeBackInMinorUnits() = runTest {
        world(answers("f8_good", FeatureIds.F8), device = false, cloud = true, granted = listOf(FeatureIds.F8)) { w ->
            val items = listOf("microwave" to "appliances", "bar stool" to "furniture").mapIndexed { n, (name, cat) ->
                Item(id = "i$n", roomId = "r", name = name, category = cat, createdAt = "x", updatedAt = "x")
            }
            val out = w.core.suggestPrices(items)
            assertEquals(mapOf("i0" to (9000L to 18000L), "i1" to (4000L to 9000L)), out.ranges.mapValues { it.value.low to it.value.high })
        }
    }

    @Test fun f8AnAnswerWithWrongRowNumbersPricesNothing() = runTest {
        world(answers("t19_price_ids", FeatureIds.F8), device = false, cloud = true, granted = listOf(FeatureIds.F8)) { w ->
            val items = listOf("kettle", "toaster", "blender").mapIndexed { n, name -> Item(id = "i$n", roomId = "r", name = name, createdAt = "x", updatedAt = "x") }
            val out = w.core.suggestPrices(items)
            assertTrue(out.ranges.isEmpty())
            assertEquals(3, out.noPrice.size)
        }
    }

    @Test fun f1ThePhotoRowsDropWallsAndFloors() = runTest {
        world(answers("f1_good", FeatureIds.F1)) { w ->
            val out = w.core.readPhoto(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), 64, "kitchen")
            assertEquals(listOf("kettle" to 1L, "toaster" to 1L, "mug" to 4L), out.rows.map { it.name to it.qty })
            assertTrue(w.engine.calls.single().hadImage)
        }
    }

    @Test fun f1WithNoModelTheCloudIsNotAskedWithoutTheSheet() = runTest {
        world(emptyList(), device = false, cloud = true) { w ->
            val out = w.core.readPhoto(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), 64, "kitchen")
            assertEquals(Why.NO_MODEL, out.why)
            assertEquals(0, w.engine.calls.size)
        }
    }

    @Test fun f5ThePageIsReadOnTheDeviceOnly() = runTest {
        world(answers("f5_good", FeatureIds.F5)) { w ->
            val out = w.core.readPage(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), 64)!!
            assertEquals(4_000_000L, out.form.contents_limit_minor)
            assertEquals(100_000L, out.form.deductible_minor)
            assertEquals(7, out.marks.size)
            assertEquals(Side.DEVICE, w.engine.calls.single().spec.mode.let { if (it.name == "ONLY_ON_DEVICE") Side.DEVICE else Side.CLOUD })
        }
    }
}
