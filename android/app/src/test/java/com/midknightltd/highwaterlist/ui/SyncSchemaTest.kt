package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.setSync
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every row the app writes passes the cloud schema (shared/schemas), so sync sends it. A row that fails stays
 * "waiting" for ever and never reaches the person's account. The price screen wrote price_origin "cloud" or
 * "device"; the schema (and web, jobs.ts) uses "cloud_estimate" or "device_estimate".
 */
@RunWith(RobolectricTestRunner::class)
class SyncSchemaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun signedInWorld(answers: List<FakeAnswer> = emptyList()): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false),
            answers = answers,
            signedIn = true,
        )
        runBlocking { w.core.start() }
        // Cloud help on with prices granted, so the price read goes up with no sheet (as FeaturesTest f8).
        w.core.savePrivate { it.copy(consent = w.core.consent.copy(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = listOf(FeatureIds.F8))) }
        return w
    }

    /** Sends every waiting row; returns what is still waiting, with the schema's reasons. */
    private fun syncLeftovers(w: DebugWorld): Map<String, List<String>> {
        runBlocking { w.core.syncNow() }
        return w.core.workspace.value.unsynced.associateWith { w.core.syncProblems.value[it] ?: emptyList() }
    }

    @Test fun aPriceFromThePriceScreenReachesTheAccount() {
        val w = signedInWorld(listOf(FakeAnswer(feature = FeatureIds.F8, side = "IN_CLOUD", text = """{"estimates":[{"n":1,"low":400,"high":600}]}""", times = 1)))
        Seed.claim(w.core)
        val room = w.core.workspace.value.orderedRooms.first().id
        w.core.saveItem(w.core.makeItem(room, "Smart TV", 1, "appliances", confirmed = true).copy(damageState = "destroyed"))
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Prices) }
        rule.waitForIdle()
        rule.onNodeWithTag("prices-suggest", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) { w.core.workspace.value.items.values.any { it.priceState == "estimate" } }
        val tv = w.core.workspace.value.items.values.first { it.priceState == "estimate" }
        assertTrue(tv.priceOrigin in setOf("device_estimate", "cloud_estimate"), "price_origin as the schema and web write it, was ${tv.priceOrigin}")
        assertEquals(emptyMap(), syncLeftovers(w), "every row reaches the account")
        // The chip still names where the price came from.
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText(S("chip.cloud")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theTestSeedPassesTheCloudSchema() {
        val w = signedInWorld()
        Seed.populated(w.core)
        assertEquals(emptyMap(), syncLeftovers(w), "the seed models real data, so every row of it syncs")
    }

    /** As web S02 Setup: with Sync my list on (a new install), setup says where the list goes; with it off it says nothing. */
    @Test fun setupSaysTheListIsSavedToTheAccountOnlyWhenSyncIsOn() {
        val w = signedInWorld()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Setup) }
        rule.waitForIdle()
        assertTrue(w.core.consent.syncOn)
        rule.onNodeWithTag("setup-sync-line", useUnmergedTree = true).assertExists()
        assertEquals(1, rule.onAllNodes(androidx.compose.ui.test.hasText(S("setup.sync_line")), useUnmergedTree = true).fetchSemanticsNodes().size)
        w.core.setSync(false)
        rule.waitForIdle()
        rule.onNodeWithTag("setup-sync-line", useUnmergedTree = true).assertDoesNotExist()
    }
}
