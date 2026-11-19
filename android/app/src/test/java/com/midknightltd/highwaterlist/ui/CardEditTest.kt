package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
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

/**
 * Spec C R41: a card read from the booklet has a real quote, and the person edits its amount. The quote, its hash and
 * the booklet's own amount words stay as they were (the original text match); the edited amount is a separate value,
 * marked as edited by the person, and both show on the card.
 */
@RunWith(RobolectricTestRunner::class)
class CardEditTest {
    @get:Rule val rule = createComposeRule()
    @Before fun setUp() = TestShared.install()

    private val quote = "Jewelry and watches are covered up to 1,500 dollars for any one loss."
    private val card = RuleCard(
        id = "card-r41", kind = "sub_limit", title = "Jewelry", quote = quote, page = 2, origin = "cloud", sourceId = "s1",
        sourceSha256 = "src-hash", quoteSha256 = "quote-hash", amountText = "1,500 dollars", amountMinor = 150_000, scope = "whole_claim",
        model = "gemini-3.8-flash", createdAt = "x", updatedAt = "x",
    )

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun r41AnEditedAmountStaysApartFromTheBookletsOwnWords() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.core.saveRuleCard(card)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RuleCardDetail(card.id)) }
        rule.waitForIdle()

        val field = hasSetTextAction() and hasAnyAncestor(hasTestTag("card-amount"))
        rule.onNode(field, useUnmergedTree = true).performScrollTo().performTextClearance()
        rule.onNode(field, useUnmergedTree = true).performTextInput("2000")
        rule.waitForIdle()
        rule.onNodeWithText(S("card.edited"), useUnmergedTree = true).performScrollTo()
        rule.onNodeWithText("1,500 dollars", useUnmergedTree = true).performScrollTo()
        rule.onNodeWithText(quote, useUnmergedTree = true).performScrollTo()
        tap("card-read")
        tap("card-tick")
        tap("card-use")

        val saved = w.core.workspace.value.ruleCards.getValue(card.id)
        assertEquals(listOf(quote, "quote-hash", "src-hash", "1,500 dollars", "cloud", 2), listOf(saved.quote, saved.quoteSha256, saved.sourceSha256, saved.amountText, saved.origin, saved.page), "the original text match")
        assertEquals(200_000L, saved.amountMinor, "the edited value")
        assertEquals(true, saved.edited, "marked as the person's edit")
    }
}
