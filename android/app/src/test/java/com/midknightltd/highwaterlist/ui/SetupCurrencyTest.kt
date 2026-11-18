package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.midknightltd.highwaterlist.data.Format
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S2 Money (spec A S2, Rev: A5, E16), as web S02Setup.tsx and iPhone S02Setup.swift: the 11 listed codes from
 * shared/tables/currencies.json, the device's own currency first, and "Other" with a 3 letter "Currency code" and
 * "Decimal places" 0 to 3 that shows an example amount.
 */
@RunWith(RobolectricTestRunner::class)
class SetupCurrencyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun has(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        runBlocking { w.core.start() }
        return w
    }

    @Test fun theDeviceCurrencyIsFirstPick() {
        assertEquals("JMD", localeCurrency("JM"))
        assertEquals("XCD", localeCurrency("LC"))
        assertEquals("EUR", localeCurrency("FR"))
        assertEquals("USD", localeCurrency("ZZ"))
    }

    @Test fun theListedCodesAndOtherWithItsCodeAndPlaces() {
        val w = world()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Setup) }
        rule.waitForIdle()
        for (code in listOf("CAD", "USD", "JMD", "GBP", "EUR", "AUD", "BBD", "BSD", "TTD", "XCD", "MXN")) {
            assertTrue(rule.onAllNodes(hasText(code, substring = true) and hasAnyAncestor(hasTestTag("setup-money")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "S2 lists $code")
        }
        assertFalse(has(S("setup.other_code")), "the code box shows only for Other")
        rule.onNode(hasText(S("cause.other")) and hasAnyAncestor(hasTestTag("setup-money"))).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(has(S("setup.other_code")) && has(S("setup.places")))
        val code = hasSetTextAction() and hasAnyAncestor(hasTestTag("setup-code"))
        rule.onNode(code).performScrollTo().performTextReplacement("is")
        rule.waitForIdle()
        rule.onNodeWithText(S("setup.start")).performScrollTo().performClick(); rule.waitForIdle()
        assertTrue(has(S("setup.other_code_error")), "a code that is not 3 letters says Use 3 capital letters")
        assertNull(w.core.workspace.value.claim, "no claim with a bad code")
        rule.onNode(code).performTextReplacement("isk")
        rule.onNode(hasText("0") and hasAnyAncestor(hasTestTag("setup-places"))).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(has(S("setup.example", "amount" to Format.money(1234L, "ISK", 0))), "the example amount follows the places")
        rule.onNodeWithText(S("setup.start")).performScrollTo().performClick(); rule.waitForIdle()
        val claim = w.core.workspace.value.claim!!
        assertEquals("ISK", claim.currency)
        assertEquals(0, claim.currencyPlaces)
    }

    @Test fun aListedCodeShowsItsExample() {
        val w = world()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Setup) }
        rule.waitForIdle()
        rule.onNode(hasText("JMD") and hasAnyAncestor(hasTestTag("setup-money"))).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("setup-money").assertExists()
        assertTrue(has(S("setup.example", "amount" to Format.money(123450L, "JMD", 2))))
    }
}
