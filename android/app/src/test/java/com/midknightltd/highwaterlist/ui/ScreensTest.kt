package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.midknightltd.highwaterlist.data.tryCloud
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.fail

/** Every screen and state, on every phone size: a picture, and the layout rules measured on the live tree. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ScreensTest(private val phone: Phone) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun phones(): List<Array<Any>> = PHONES.map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createComposeRule()

    @org.junit.After fun resetFont() = LinearFont.off()

    @Before fun setUp() {
        TestShared.install()
        RuntimeEnvironment.setQualifiers("w${phone.w}dp-h${phone.h}dp-xxhdpi")
        RuntimeEnvironment.setFontScale(phone.fontScale)
        LinearFont.on(phone.fontScale)
    }

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun shoot(name: String, world: DebugWorld, screen: Screen, act: () -> Unit = {}) {
        rule.setContent {
            HighwaterListApp(core = world.core, initialScreen = screen)
        }
        rule.waitForIdle()
        act()
        rule.waitForIdle()
        CaptureKit.save(rule, "${phone.name}/$name")
        val problems = CaptureKit.layoutProblems(rule, phone.w, rule.density.density)
        if (problems.isNotEmpty()) fail("$name on ${phone.name}:\n" + problems.joinToString("\n"))
    }

    private fun world(online: Boolean = true, cloud: Boolean = true): DebugWorld {
        return DebugWorld(scope(), online = online, config = mutableMapOf("cloud_enabled" to "$cloud"))
    }

    @Test fun s1Tour() = shoot("S1-tour", world(), Screen.Tour)

    @Test fun s2Setup() = shoot("S2-setup", world(), Screen.Setup)

    @Test fun s3ListEmpty() = shoot("S3-list-empty", world().also { Seed.claim(it.core) }, Screen.Main(MainTab.List))

    @Test fun s3ListPopulated() = shoot("S3-list-populated", world().also { Seed.populated(it.core) }, Screen.Main(MainTab.List))

    @Test fun s4RoomEmpty() = world().let { w ->
        Seed.claim(w.core)
        val roomId = w.core.workspace.value.orderedRooms.first().id
        shoot("S4-room-empty", w, Screen.RoomDetail(roomId))
    }

    @Test fun s4RoomPopulated() = world().let { w ->
        Seed.populated(w.core)
        val roomId = w.core.workspace.value.orderedRooms.first().id
        shoot("S4-room-populated", w, Screen.RoomDetail(roomId))
    }

    @Test fun s5Photo() = world().let { w ->
        Seed.claim(w.core)
        val roomId = w.core.workspace.value.orderedRooms.first().id
        shoot("S5-photo", w, Screen.PhotoReview(roomId))
    }

    @Test fun s6Line() = world().let { w ->
        Seed.claim(w.core)
        val roomId = w.core.workspace.value.orderedRooms.first().id
        shoot("S6-line", w, Screen.LineScreen(roomId))
    }

    @Test fun s7Item() = world().let { w ->
        val itemId = Seed.populated(w.core)
        shoot("S7-item", w, Screen.ItemDetail(itemId))
    }

    @Test fun s8Doubles() = world().let { w ->
        Seed.doubles(w.core)
        shoot("S8-doubles", w, Screen.Doubles)
    }

    @Test fun s8DoublesEmpty() = world().let { w ->
        Seed.claim(w.core)
        shoot("S8-doubles-empty", w, Screen.Doubles)
    }

    @Test fun s9WhatElse() = world().let { w ->
        Seed.claim(w.core)
        val roomId = w.core.workspace.value.orderedRooms.first().id
        shoot("S9-what-else", w, Screen.WhatElse(roomId))
    }

    @Test fun s10Prices() = world().let { w ->
        Seed.populated(w.core)
        shoot("S10-prices", w, Screen.Prices)
    }

    @Test fun s11Policy() = world().let { w ->
        Seed.populated(w.core)
        shoot("S11-policy", w, Screen.Main(MainTab.Policy))
    }

    @Test fun s12Page() = world().let { w ->
        Seed.populated(w.core)
        shoot("S12-page", w, Screen.PersonalPageScreen)
    }

    @Test fun s13Booklet() = world().let { w ->
        Seed.claim(w.core)
        shoot("S13-booklet", w, Screen.Booklet)
    }

    @Test fun s21UpSheetText() = world().let { w ->
        Seed.claim(w.core)
        w.core.savePrivate { it.copy(consent = com.midknightltd.highwaterlist.data.Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        shoot("S21-up-sheet-text", w, Screen.GateScreen) {
            rule.waitUntil(5_000) { w.core.config.freshThisSession }
            w.scope.launch { w.core.tryCloud("Name three things people keep in a kitchen.") }
            rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("up-send"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test fun s14NewLimit() = world().let { w ->
        Seed.populated(w.core)
        shoot("S14-new-limit", w, Screen.RuleCardDetail(NEW_CARD, "sub_limit"))
    }

    @Test fun s14NewDate() = world().let { w ->
        Seed.populated(w.core)
        shoot("S14-new-date", w, Screen.RuleCardDetail(NEW_CARD, "deadline"))
    }

    @Test fun s14RuleCard() = world().let { w ->
        Seed.populated(w.core)
        val cardId = w.core.workspace.value.ruleCards.keys.first()
        shoot("S14-rule-card", w, Screen.RuleCardDetail(cardId))
    }

    @Test fun s15Send() = world().let { w ->
        Seed.populated(w.core)
        shoot("S15-send", w, Screen.Main(MainTab.Send))
    }

    @Test fun s16Letter() = world().let { w ->
        Seed.populated(w.core)
        shoot("S16-letter", w, Screen.LetterScreen)
    }

    @Test fun s17Export() = world().let { w ->
        Seed.populated(w.core)
        shoot("S17-export", w, Screen.ExportScreen)
    }

    @Test fun s18Offer() = world().let { w ->
        Seed.populated(w.core)
        shoot("S18-offer", w, Screen.OfferCheckScreen)
    }

    @Test fun s19More() = world().let { w ->
        Seed.populated(w.core)
        shoot("S19-more", w, Screen.Main(MainTab.More))
    }

    @Test fun s20Model() = world().let { w ->
        Seed.claim(w.core)
        shoot("S20-model", w, Screen.GateScreen)
    }

    @Test fun s21WhatGoesUp() = world().let { w ->
        Seed.claim(w.core)
        shoot("S21-what-goes-up", w, Screen.WhatGoesUpScreen())
    }

    @Test fun s22Ledger() = world().let { w ->
        Seed.claim(w.core)
        shoot("S22-ledger", w, Screen.LedgerScreen)
    }

    @Test fun s23About() = shoot("S23-about", world(), Screen.AboutScreen)

    @Test fun s24PhotoView() = world().let { w ->
        Seed.populated(w.core)
        val photoId = w.core.workspace.value.photos.keys.first()
        shoot("S24-photo-view", w, Screen.PhotoScreen(photoId))
    }
}
