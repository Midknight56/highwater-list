package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.data.answerEligibility
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// An app may forbid "Do not ask again" for one feature (WhatGoesUp.canRememberFor); the sheet must not offer it there.
@RunWith(RobolectricTestRunner::class)
class UpSheetCanRememberTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @After fun tearDown() = scope.cancel()
    @Before fun setUp() = TestShared.install()

    @Test fun appCanHideDoNotAskAgainForOneTextFeatureOnly() {
        val core = DebugWorld(scope).core
        kotlinx.coroutines.runBlocking { core.start() }
        val refused = "policy_refused"
        val allowed = "policy_allowed"
        core.whatGoesUp.canRememberFor = { it != refused }
        core.answerEligibility(true, "US")
        core.setCloudHelp(true)
        rule.setContent { UpSheetHost(core) }

        val refusedAsk = open(core, refused, "A test sentence.")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("up-send").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("up-dont-ask").assertDoesNotExist()
        rule.onNodeWithTag("up-not-now").performClick()
        rule.waitUntil(5_000) { refusedAsk.answer.isCompleted }
        core.sheetFlow.value = null

        val allowedAsk = open(core, allowed, "Another test sentence.")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("up-send").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("up-dont-ask").assertExists()
        rule.onNodeWithTag("up-not-now").performClick()
        rule.waitUntil(5_000) { allowedAsk.answer.isCompleted }
        core.sheetFlow.value = null
    }

    private fun open(core: com.midknightltd.highwaterlist.data.Core, feature: String, text: String) =
        com.midknightltd.highwaterlist.data.Core.SheetRequest(Payload(feature, text), CompletableDeferred<Decision>())
            .also { core.sheetFlow.value = it }
}
