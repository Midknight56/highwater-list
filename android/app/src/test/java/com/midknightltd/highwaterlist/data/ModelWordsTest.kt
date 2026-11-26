package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A phone model answers in Markdown ("1. **Circle**"). Every place that shows model words shows plain text: the marks
 * go and the words stay, in what is shown and in what is kept. The booklet's quotes are never changed.
 */
@RunWith(RobolectricTestRunner::class)
class ModelWordsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.world(feature: String, text: String, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true),
            answers = listOf(FakeAnswer(feature, side = "ON_DEVICE", text = text)))
        w.core.start()
        try { block(w) } finally { scope.cancel() }
    }

    private fun picture() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    @Test fun photoRows() = runTest {
        world(FeatureIds.F1, """{"items":[{"name":"**kettle**","qty":1,"cat":"kitchenware"}]}""") { w ->
            assertEquals(listOf("kettle"), w.core.readPhoto(picture(), 64, "kitchen").rows.map { it.name })
        }
    }

    @Test fun typedLineRows() = runTest {
        world(FeatureIds.F2, """{"items":[{"name":"**kettle**","qty":1,"cat":"other","age_years":null,"room":null},{"name":"*toaster*","qty":1,"cat":"other","age_years":null,"room":null}]}""") { w ->
            val out = w.core.readLine("a kettle")
            assertEquals(listOf("kettle"), out.rows.map { it.name })
            assertEquals(listOf("toaster"), out.left.map { it.name })
        }
    }

    @Test fun emptyModelLineLeavesNoProposal() = runTest {
        val line = "nothing was damaged in the garage"
        world(FeatureIds.F2, """{"items":[{"name":"nothing","qty":1,"cat":"other","age_years":null,"room":null}]}""") { w ->
            val out = w.core.readLine(line)
            assertEquals(emptyList<Any>(), out.rows)
            assertEquals(false, out.plain)
        }
    }

    @Test fun anEmptyListKeepsTheTypedLine() = runTest {
        world(FeatureIds.F2, """{"items":[]}""") { w ->
            assertEquals(listOf("55 inch tv"), w.core.readLine("55 inch tv").rows.map { it.name })
        }
    }

    @Test fun damageNote() = runTest {
        world(FeatureIds.F3, "**Water** reached the *sofa*.") { w ->
            val item = Item(id = "i1", roomId = "r", name = "sofa", createdAt = "x", updatedAt = "x")
            assertEquals("Water reached the sofa.", w.core.writeNote(item, "water reached it").text)
        }
    }

    @Test fun noDamageKeepsTheRecordedWords() = runTest {
        world(FeatureIds.F3, "The bike is damaged.") { w ->
            val item = Item(id = "i1", roomId = "r", name = "Bike", createdAt = "x", updatedAt = "x")
            assertEquals(NoteOut("fine, no damage", null), w.core.writeNote(item, "fine, no damage"))
        }
    }

    @Test fun whatElsePills() = runTest {
        world(FeatureIds.F7, """{"suggestions":["**bath mat**","`shower curtain`"]}""") { w ->
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            val out = w.core.whatElse(w.core.workspace.value.orderedRooms.first(), emptyList(), emptyList())
            assertEquals(listOf("bath mat", "shower curtain"), out.pills.filter { it.source == "model" }.map { it.name })
        }
    }

    @Test fun markupInTheLetterOpeningIsRejectedAsSent() = runTest {
        world(FeatureIds.F6, "Please help me with my claim after the **hurricane**.") { w ->
            val out = w.core.writeLetter(LetterIn("hurricane", listOf("advance"), hasEstimates = false, hasOverLimit = false))
            assertTrue(out.builtin)
            assertTrue(!out.body.startsWith("Please help me with my claim"))
        }
    }

    @Test fun yourPageFields() = runTest {
        world(FeatureIds.F5, """{"insured_name":"**Sam Lee**","address":null,"policy_number":"`HL_22017`","contents_limit_text":"**Contents limit: 50,000**","deductible_text":null,"period_start":null,"period_end":null}""") { w ->
            val form = w.core.readPage(picture(), 64)!!.form
            assertEquals("Sam Lee", form.insured_name)
            assertEquals("HL_22017", form.policy_number)
            assertEquals(5_000_000L, form.contents_limit_minor)
        }
    }

    @Test fun tryIt() = runTest {
        world(FeatureIds.F3, "1. **Circle**\n2. *Square*") { w ->
            assertEquals("1. Circle\n2. Square", (w.core.tryDevice("two shapes") as TryOut.Answer).text)
        }
    }

    @Test fun bookletCardTitlesAndTheQuoteStays() {
        val quote = "Jewelry is covered up to $1,500 for any one loss."
        val p = BookletPayload("w", "s", "sha", listOf(BookletPage(4, quote)), emptyList())
        val done = listOf(PartDone(0, listOf(
            RawCard("sub_limit", "**Jewelry**", quote, 4, "$1,500", null),
            RawCard("sub_limit", "*Art*", "Art is covered up to $5,000.", 4, "$5,000", null),
        )))
        var n = 0
        val (kept, left, _) = checkCards(p, done, 2, "2026-11-17T00:00:00Z") { "id${n++}" }
        assertEquals(listOf("Jewelry"), kept.map { it.title })
        assertEquals(listOf("Art"), left.map { it.title })
        assertEquals(quote, kept.single().quote)
    }
}
