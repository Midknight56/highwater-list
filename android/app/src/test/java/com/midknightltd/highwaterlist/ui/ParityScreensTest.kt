package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.highwaterlist.data.BOOKLET_JOB
import com.midknightltd.highwaterlist.data.BookletResult
import com.midknightltd.highwaterlist.data.BookletSource
import com.midknightltd.highwaterlist.data.LeftCard
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.fail

/** The new web parity states (S8 picks, S11 booklet lines, S15 fix lines) on every phone size: a picture and the layout rules. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ParityScreensTest(private val phone: Phone) {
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

    private fun world(populated: Boolean = true): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        if (populated) Seed.populated(w.core) else Seed.claim(w.core)
        return w
    }

    private fun shoot(name: String, w: DebugWorld, screen: Screen) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = screen) }
        rule.waitForIdle()
        CaptureKit.save(rule, "${phone.name}/$name")
        val problems = CaptureKit.layoutProblems(rule, phone.w, rule.density.density)
        if (problems.isNotEmpty()) fail("$name on ${phone.name}:\n" + problems.joinToString("\n"))
    }

    @Test fun s8DoublesPicks() {
        val w = world(populated = false)
        val room = w.core.workspace.value.orderedRooms.first().id
        w.core.saveItem(
            w.core.makeItem(room, "Floor lamp", confirmed = true).copy(
                damageState = "damaged", priceState = "confirmed", unitPriceMinor = 4000, priceChecked = true,
                damageNote = "Water to the knee, the base is rusted", photoIds = (1..8).map { "pa$it" }, createdAt = "2026-01-01T00:00:00.000Z",
            ),
        )
        w.core.saveItem(
            w.core.makeItem(room, "floor lamps", confirmed = true).copy(
                damageState = "damaged", priceState = "estimate", estLowMinor = 6000, estHighMinor = 9000,
                damageNote = "Soaked through", photoIds = (1..7).map { "pb$it" }, createdAt = "2026-01-02T00:00:00.000Z",
            ),
        )
        shoot("S8-doubles-picks", w, Screen.Doubles)
    }

    @Test fun s11BookletReading() {
        val w = world()
        runBlocking {
            w.core.env.store.putFile("work/j/payload.json", """{"work_id":"j","source_id":"s","source_sha256":"x","pages":[],"parts":[{"file":"a","bytes":1,"map":[1]},{"file":"b","bytes":1,"map":[1]}]}""".toByteArray())
            w.core.env.jobStore.put(CloudJob(id = "j", kind = BOOKLET_JOB, status = JobStatus.RUNNING, payloadRef = "work/j/payload.json", createdAt = 1, leaseUntil = w.core.env.clock.nowMs() + 3_600_000L))
        }
        shoot("S11-booklet-reading", w, Screen.Main(MainTab.Policy))
    }

    @Test fun s11BookletDoneWithLeftOut() {
        val w = world()
        w.core.savePrivate {
            it.copy(
                policySource = BookletSource("s", leftOut = 2, unreadable = 1, pages = 12),
                bookletResult = BookletResult("s", found = 4, dropped = 1, left = listOf(LeftCard("sub_limit", "Jewelry cap", "Jewelry up to 1,000", "amount")), pagesSent = 9, at = w.core.now()),
            )
        }
        shoot("S11-booklet-done", w, Screen.Main(MainTab.Policy))
    }

    @Test fun s15PolicyNumberLine() {
        val w = world()
        w.core.savePage(w.core.page!!.copy(policyNumber = ""))
        w.core.saveLetter("Dear {{insurer}}", emptyList())
        shoot("S15-send-policy-number", w, Screen.Main(MainTab.Send))
    }

    @Test fun s15EmptyAddItems() = shoot("S15-send-empty", world(populated = false), Screen.Main(MainTab.Send))
}
