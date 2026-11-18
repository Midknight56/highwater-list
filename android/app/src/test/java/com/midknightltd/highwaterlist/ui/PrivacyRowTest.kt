package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals

/** The Privacy row on More opens the hosted policy page (web /privacy, built from PRIVACY.md), as on web. */
@RunWith(RobolectricTestRunner::class)
class PrivacyRowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun thePrivacyRowOpensTheHostedPolicyPage() {
        val opened = mutableListOf<String>()
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } }) {
                HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More))
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("more-privacy", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("https://highwater-list.web.app/privacy"), opened)
    }

    @Test fun thePolicyThePageIsBuiltFromListsEveryEvent() {
        val root = TestShared.dir.parentFile
        val policy = File(root, "PRIVACY.md").readText(Charsets.UTF_8)
        val events = Json.parseToJsonElement(File(TestShared.dir, "tables/events.json").readText(Charsets.UTF_8)).jsonObject.keys
        assertEquals(emptyList(), events.filter { !policy.contains("`$it`") })
    }
}
