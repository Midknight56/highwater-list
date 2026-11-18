package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
import com.midknightltd.highwaterlist.ui.closedReason
import com.midknightltd.highwaterlist.ui.reasonWords
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Spec A section 9a rows on Android that had a web test only: T01, T10, T12 (a) and (c), T38. */
@RunWith(RobolectricTestRunner::class)
class AcceptanceAndroidTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.world(
        answers: List<FakeAnswer>,
        device: Boolean = true,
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
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.NOT_NOW }
        try { block(w) } finally { scope.cancel() }
    }

    /** T01: a row with no name is rejected (reason schema), one retry is asked, then the plain row; the ledger shows 2 rejected. */
    @Test fun t01ARowWithNoNameIsRejectedTwiceThenThePlainRowIsKept() = runTest {
        val bad = """{"items":[{"qty":1,"cat":"furniture","age_years":null,"room":null}]}"""
        world(listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", text = bad))) { w ->
            val out = w.core.readLine("sofa")
            assertTrue(out.plain, "the plain code row")
            assertEquals(listOf("sofa"), out.rows.map { it.name })
            assertEquals(2, w.engine.calls.count { it.spec.feature == FeatureIds.F2 }, "one retry")
            val rejected = w.env.ledgerStore.all().filter { it.feature == FeatureIds.F2 && !it.ok }
            assertEquals(2, rejected.size, "the ledger shows 2 rejected: ${w.env.ledgerStore.all()}")
            // The kit keeps the rule as the reason; a schema reject starts with the word schema.
            assertTrue(rejected.all { it.rejectReason!!.startsWith("schema") }, "each for the schema: ${rejected.map { it.rejectReason }}")
            assertEquals(2, w.core.ledger.counts(listOf(FeatureIds.F2)).single().rejected, "the ledger screen count")
        }
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /**
     * T10: one copy of each prompt. No Android source holds the first line of any shared/prompts file, and the copy
     * the app reads from its packed assets has the same SHA-256 as the source file.
     */
    @Test fun t10EachPromptHasOneCopyAndThePackedCopyIsTheSameBytes() {
        val prompts = File(TestShared.dir, "prompts").listFiles { f -> f.extension == "txt" }!!.sortedBy { it.name }
        assertTrue(prompts.size >= 9, "the prompts folder: ${prompts.map { it.name }}")
        val android = File(TestShared.dir, "../android")
        val sources = listOf("app/src/main", "app/src/debug", "app/src/release", "kit/src/main")
            .map { File(android, it) }.filter { it.isDirectory }
            .flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml", "json", "txt") }.toList() }
        assertTrue(sources.size > 20, "Android sources found: ${sources.size}")
        val assets = ApplicationProvider.getApplicationContext<android.content.Context>().assets
        for (p in prompts) {
            val first = p.readLines(Charsets.UTF_8).first { it.isNotBlank() }.trim()
            val hits = sources.filter { it.readText(Charsets.UTF_8).contains(first) }.map { it.relativeTo(android).path }
            assertEquals(emptyList(), hits, "the first line of ${p.name} is copied into Android source")
            val packed = assets.open("shared/prompts/${p.name}").use { it.readBytes() }
            assertEquals(sha(p.readBytes()), sha(packed), "the packed copy of ${p.name}")
        }
    }

    private val page = PersonalPage(
        insuredName = "Dana Whitfield", address = "14 Harbour Road", policyNumber = "HP-4471-22", claimNumber = "CL-9081",
        contentsLimitMinor = 5000000, deductibleMinor = 100000, updatedAt = "x",
    )
    private val values = listOf(page.insuredName, page.address, page.policyNumber, page.claimNumber)

    /** T12 (a): every payload type, built with a personal page loaded, holds none of the page's values. */
    @Test fun t12aEveryPayloadBuiltWithAPersonalPageLoadedHoldsNoneOfItsValues() = runTest {
        world(emptyList()) { w ->
            assertTrue(w.core.loadWalkthrough(), "the walkthrough claim loads")
            assertTrue(w.core.savePage(page), "the page is saved")
            assertEquals("HP-4471-22", w.core.personalValues().policy_number)
            val room = w.core.rooms.first()
            w.core.readLine("two lamps and a kettle")
            w.core.writeNote(w.core.items.first(), "soaked by the flood")
            w.core.whatElse(room, w.core.items.filter { it.roomId == room.id }.map { it.name }, emptyList())
            w.core.writeLetter(LetterIn("flood", listOf("advance", "adjuster_visit"), hasEstimates = true, hasOverLimit = false))
            w.core.suggestPrices(w.core.items.take(3))
            val sent = w.engine.calls.map { it.prompt }
            val features = w.engine.calls.map { it.spec.feature }.toSet()
            assertTrue(features.size >= 5, "five payload types asked: $features")
            val built = sent + listOf(
                letterPrompt(LetterIn("flood", listOf("more_time"), hasEstimates = false, hasOverLimit = true)),
                pricePrompt(w.core.items.map { it.name to it.category }, "CA", "CAD"),
                w.core.photoPrompt(room.kind).second,
            )
            for (text in built) for (v in values) assertTrue(v !in text, "\"$v\" is in a request: ${text.take(200)}")
        }
    }

    /** T12 (a): a typed line that holds the policy number never goes up; the plain row says why. */
    @Test fun t12aATypedLineThatHoldsThePolicyNumberNeverGoesUp() = runTest {
        var asked = 0
        world(emptyList(), device = false) { w ->
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = emptyList(), updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { asked++; Decision.SEND }
            assertTrue(w.core.savePage(page))
            val out = w.core.readLine("policy HP-4471-22 sofa")
            assertTrue(out.plain)
            assertEquals(Why.PERSONAL, out.why)
            assertEquals(0, asked, "no What goes up sheet")
            assertEquals(0, w.engine.calls.size, "no call")
        }
    }

    /** T12 (c): the F6 builder's input has exactly four fields, none of them personal. */
    @Test fun t12cTheLetterBuilderInputHasExactlyFourFields() {
        val fields = LetterIn::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.isSynthetic }.map { it.name }
        assertEquals(setOf("cause", "asks", "hasEstimates", "hasOverLimit"), fields.toSet())
        assertEquals(4, fields.size)
    }

    /** One T38 case: the open case changed in one way. */
    private class Gate(var adult: String = "yes", var country: String = "CA", var fresh: Boolean = true, val config: MutableMap<String, String> = mutableMapOf("cloud_enabled" to "true"))

    private suspend fun TestScope.gate(g: Gate, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope,
            device = FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", text = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}""")),
            config = g.config,
            online = g.fresh,
        )
        w.core.start()
        // With no signal at start there is no fresh fetch; the signal then comes back without a new fetch.
        if (!g.fresh) w.setOnline(true)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = g.adult, currentCountry = g.country, textFeatures = listOf(FeatureIds.F2), updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        try { block(w) } finally { scope.cancel() }
    }

    @Test fun t38TheOpenCaseIsOpen() = runTest {
        gate(Gate()) { w ->
            assertEquals(null, w.core.closedReason())
            assertTrue(w.core.cloudOpen())
            assertEquals(false, w.core.readLine("sofa").plain, "the cloud answers")
        }
    }

    /** T38: each check alone keeps every cloud path closed, and S21 has words for why. */
    @Test fun t38EachCheckAloneClosesTheGateAndSaysWhy() = runTest {
        val cases = listOf<Triple<String, (Gate) -> Unit, String>>(
            Triple("18+ no", { it.adult = "no" }, "age"),
            Triple("GB", { it.country = "GB" }, "country"),
            Triple("DE", { it.country = "DE" }, "country"),
            Triple("IN", { it.country = "IN" }, "country"),
            Triple("no fresh fetch", { it.fresh = false }, "fetch"),
            Triple("cloud_enabled false", { it.config["cloud_enabled"] = "false" }, "release_off"),
            Triple("fetched list differs", { it.config["cloud_allowed_countries"] = """["US","CA"]""" }, "allowed_list"),
            Triple("fetched list does not parse", { it.config["cloud_allowed_countries"] = "[US" }, "allowed_list"),
        )
        for ((name, change, why) in cases) {
            val g = Gate().also(change)
            gate(g) { w ->
                assertEquals(why, w.core.closedReason(), name)
                assertTrue(!w.core.cloudOpen(), "$name: the gate is closed")
                val words = reasonWords(why)
                assertTrue(words.isNotBlank() && !words.startsWith("more.") && !words.startsWith("err."), "$name: S21 words: $words")
                val out = w.core.readLine("sofa")
                assertTrue(out.plain, "$name: the plain row")
                assertEquals(Why.CLOSED, out.why, name)
                assertEquals(0, w.engine.calls.size, "$name: no call")
            }
        }
    }
}
