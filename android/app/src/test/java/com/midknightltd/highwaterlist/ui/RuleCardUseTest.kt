package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * S14 "Use this rule", as web S14 and spec A S14 and 6d: a booklet limit (scope "quote only") is used only after
 * Whole claim or items are picked; a deadline only with Calendar days or Exact date. "Words only" stays the quote.
 * The cloud schema and the Firestore rules refuse both in use, so such a card would never reach the account.
 */
@RunWith(RobolectricTestRunner::class)
class RuleCardUseTest {
    @get:Rule val rule = createComposeRule()

    private fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        Seed.claim(w.core)
        return w
    }

    private fun booklet(w: DebugWorld, kind: String): RuleCard {
        val t = w.core.now()
        val c = RuleCard(
            id = java.util.UUID.randomUUID().toString(), kind = kind,
            title = if (kind == "deadline") "Proof of loss" else "Jewelry limit", origin = "cloud",
            quote = if (kind == "deadline") "Send proof of loss within 60 business days." else "We pay up to $1,500 for jewelry.",
            page = 14, sourceId = java.util.UUID.randomUUID().toString(), quoteSha256 = "a".repeat(64), sourceSha256 = "b".repeat(64),
            amountMinor = if (kind == "sub_limit") 150_000L else null, scope = "quote_only",
            createdAt = t, updatedAt = t,
        )
        w.core.saveRuleCard(c)
        return c
    }

    private fun open(w: DebugWorld, id: String) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RuleCardDetail(id)) }
        rule.waitForIdle()
    }

    private fun tap(tag: String) { rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick(); rule.waitForIdle() }
    private fun tapText(text: String) { rule.onNodeWithText(text, useUnmergedTree = true).performScrollTo().performClick(); rule.waitForIdle() }

    @Test fun aBookletLimitIsUsedOnlyAfterAScopeIsPicked() {
        val w = world()
        val c = booklet(w, "sub_limit")
        open(w, c.id)
        tap("card-read")
        tap("card-tick")
        rule.onNodeWithTag("card-use", useUnmergedTree = true).assertIsNotEnabled()
        rule.onNodeWithTag("card-why-limit", useUnmergedTree = true).assertExists()
        tapText(S("card.whole"))
        rule.onNodeWithTag("card-use", useUnmergedTree = true).assertIsEnabled()
        tap("card-use")
        val saved = w.core.workspace.value.ruleCards.getValue(c.id)
        assertEquals(true, saved.inUse)
        assertEquals("whole_claim", saved.scope)
    }

    @Test fun aDeadlineOnWordsOnlyCannotBeUsedAndSaysTheAppDoesNoDateMath() {
        val w = world()
        val c = booklet(w, "deadline")
        open(w, c.id)
        tap("card-read")
        tapText(S("card.words"))
        tap("card-tick")
        rule.onNodeWithTag("card-use", useUnmergedTree = true).assertIsNotEnabled()
        rule.onNodeWithTag("card-no-math", useUnmergedTree = true).assertExists()
        tapText(S("card.calendar"))
        rule.onNodeWithTag("card-why-date", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("card-days", useUnmergedTree = true).assertExists()
    }

    @Test fun aDeadlineSavedWithWhatIsDueLeftAsShownSavesThatChoice() {
        val w = world()
        val c = booklet(w, "deadline")
        open(w, c.id)
        tap("card-read")
        tapText(S("card.calendar"))
        val field = androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("card-days"))
        rule.onNode(field, useUnmergedTree = true).performScrollTo().performTextInput("60")
        rule.waitForIdle()
        tap("card-tick")
        tap("card-use")
        val saved = w.core.workspace.value.ruleCards.getValue(c.id)
        assertEquals(true, saved.inUse)
        assertEquals("other", saved.deadlineTask)
    }
}

