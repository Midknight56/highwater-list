package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Spec A R08: two jobs built from different booklet files each keep their own hash, bytes and page map. */
@RunWith(RobolectricTestRunner::class)
class TwoBookletsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r08EachPayloadKeepsItsOwnHashBytesAndPageMap() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            val a = listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars."), SentPage(3, "Section 3. Proof of loss within 60 days."))
            val b = (2..9).map { SentPage(it, "Booklet B page $it. ".repeat(40 * it)) }
            assertEquals(SendOut.Queued, w.core.sendBooklet(a, 3, 1, 0, "sha-a"))
            assertEquals(SendOut.Queued, w.core.sendBooklet(b, 9, 1, 0, "sha-b"))
            val payloads = w.env.jobStore.all().map { j ->
                StoreJson.decodeFromString(BookletPayload.serializer(), w.env.store.getFile(j.payloadRef!!)!!.toString(Charsets.UTF_8))
            }.associateBy { it.sourceSha256 }
            val pa = payloads.getValue("sha-a")
            val pb = payloads.getValue("sha-b")
            assertEquals(listOf(1, 3), pa.parts.flatMap { it.map })
            assertEquals((2..9).toList(), pb.parts.flatMap { it.map }.distinct())
            assertEquals(listOf(1, 3), pa.pages.map { it.page })
            assertNotEquals(pa.workId, pb.workId)
            for (p in listOf(pa, pb)) for (part in p.parts) {
                val file = w.env.store.getFile(part.file)!!
                assertEquals(part.bytes, file.size, "each part's bytes are its own file's size")
                assertEquals(true, part.file.startsWith("work/${p.workId}/"), "each part lives in its own job's folder")
            }
            assertNotEquals(pa.parts.first().bytes, pb.parts.first().bytes)
        } finally { scope.cancel() }
    }
}
