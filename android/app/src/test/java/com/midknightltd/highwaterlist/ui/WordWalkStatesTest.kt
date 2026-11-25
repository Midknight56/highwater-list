package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.preview.Attachment
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals

/**
 * The states ScreensTest does not open with something in them, on the smallest phone at the largest text (320 dp, 200%):
 * the sent log with calls in it, the ledger, doubles, letter, export, offer check and policy of a filled claim. No word
 * may be split across lines, no text may need a sideways scroll it could avoid, and no layout rule may break.
 */
@RunWith(RobolectricTestRunner::class)
class WordWalkStatesTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val faults = mutableListOf<String>()

    @Before fun setUp() {
        TestShared.install()
        RuntimeEnvironment.setQualifiers("w320dp-h640dp-xxhdpi")
        RuntimeEnvironment.setFontScale(2f)
        LinearFont.on(2f)
    }

    @After fun tearDown() { LinearFont.off(); scope.cancel() }

    // The check itself: a heading cut inside a word is a fault, however long the word is.
    @Test fun theCheckSeesACutHeading() {
        rule.setContent {
            Column(Modifier.width(120.dp)) {
                BasicText("Acknowledgements", style = TextStyle(fontSize = 30.sp), modifier = Modifier.semantics { heading() })
            }
        }
        rule.waitForIdle()
        val found = CaptureKit.layoutProblems(rule, 320, rule.density.density).filter { it.startsWith("word split") }
        assertEquals(listOf("word split across lines: \"Acknowledgements\""), found)
    }

    @Test fun statesWithSomethingInThem() {
        val world = DebugWorld(scope)
        Seed.populated(world.core)
        world.core.whatGoesUp.recordSent(Payload("F8_price", "Prices for two lamps", emptyList()))
        world.core.whatGoesUp.recordSent(Payload("F4_booklet", "The booklet", listOf(Attachment("pdf", 123_456_789, "policy-booklet-example.pdf"))))
        val screen = mutableStateOf<Screen?>(null)
        rule.setContent { key(screen.value) { HighwaterListApp(world.core, initialScreen = screen.value) } }
        rule.waitForIdle()
        fun open(name: String, to: Screen) {
            screen.value = to
            rule.waitForIdle()
            CaptureKit.save(rule, "words-320/$name")
            val problems = CaptureKit.layoutProblems(rule, 320, rule.density.density)
            if (problems.isNotEmpty()) faults += "$name:\n" + problems.joinToString("\n")
        }
        open("sent-log", Screen.WhatGoesUpScreen())
        open("ledger", Screen.LedgerScreen)
        open("doubles", Screen.Doubles)
        open("letter", Screen.LetterScreen)
        open("export", Screen.ExportScreen)
        open("offer", Screen.OfferCheckScreen)
        open("policy", Screen.Main(MainTab.Policy))
        assertEquals(emptyList<String>(), faults)
    }
}
