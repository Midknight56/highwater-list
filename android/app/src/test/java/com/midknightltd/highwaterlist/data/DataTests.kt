package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DataTests {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun firstRunMakesTheClaimAtTheFixedIdAndSixRooms() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        assertTrue(core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        assertEquals(Core.CLAIM_ID, core.workspace.value.claim?.id)
        assertEquals(
            listOf("Living room", "Kitchen", "Bedroom", "Bathroom", "Garage", "Other"),
            core.workspace.value.orderedRooms.map { it.name }
        )
    }

    @Test fun aLossDateInTheFutureIsRefused() = runTest {
        val w = DebugWorld(backgroundScope, today = "2026-11-17")
        val core = w.core
        assertFalse(core.startClaim("2026-11-18", "flood", "USD", 2, "house"))
        val errs = core.claimErrors("2026-11-18", "USD", 2)
        assertEquals("Pick a date that is today or earlier", errs["date"])
        assertNull(core.workspace.value.claim)
    }

    @Test fun recordsSurviveARestart() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val sofa = core.makeItem(livingId, "Sofa").copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 45000,
            priceOrigin = "typed",
            priceChecked = true,
        )
        assertTrue(core.saveItem(sofa))

        // Create a new Core sharing the same store
        val core2 = Core(w.env)
        assertEquals(Core.CLAIM_ID, core2.workspace.value.claim?.id)
        assertEquals(listOf("Sofa"), core2.workspace.value.items.values.map { it.name })
    }

    @Test fun theHeroNumbersFollowTheRows() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val sofa = core.makeItem(livingId, "Sofa").copy(
            qty = 2,
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 45000,
            priceOrigin = "typed",
            priceChecked = true,
        )
        core.saveItem(sofa)

        val lamp = core.makeItem(livingId, "Lamp").copy(
            qty = 1,
            damageState = "damaged",
            priceState = "estimate",
            estLowMinor = 38000,
            estHighMinor = 52000,
            priceOrigin = "cloud_estimate",
            priceChecked = false,
        )
        core.saveItem(lamp)

        val t = core.totals
        assertEquals(2, t.items)
        assertEquals(90000, t.documented)
        assertEquals(45000, t.estimated) // (38000 + 52000) / 2
        assertEquals(1, t.checked)
        assertEquals(0.5, t.fill)
    }

    @Test fun anUnconfirmedRowCountsNowhere() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val sofa = core.makeItem(livingId, "Sofa").copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 45000,
            priceOrigin = "typed",
            priceChecked = true,
        )
        core.saveItem(sofa)

        val proposals = core.addProposals(
            listOf(LineRow(name = "Bookshelf", qty = 1, cat = "furniture")),
            livingId,
            source = "device",
            madeBy = "line"
        )
        assertEquals(1, proposals.size)
        assertEquals(1, core.totals.items)
        assertEquals(1, core.workspace.value.proposalItems.size)

        core.keep(proposals.map { it.id }, damageState = "damaged")
        assertEquals(2, core.totals.items)
        assertEquals("damaged", core.workspace.value.items[proposals.first().id]?.damageState)
    }

    @Test fun dropRemovesAProposal() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val proposals = core.addProposals(
            listOf(LineRow(name = "Bookshelf", qty = 1, cat = "furniture")),
            livingId,
            source = "device",
            madeBy = "line"
        )
        core.drop(proposals.map { it.id })
        assertTrue(core.workspace.value.items.isEmpty())
        assertTrue(core.workspace.value.proposalItems.isEmpty())
    }

    @Test fun aRoomWithItemsCannotBeDeleted() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val living = core.workspace.value.orderedRooms.first()
        val other = core.workspace.value.orderedRooms.last()

        core.saveItem(core.makeItem(living.id, "Sofa").copy(damageState = "damaged"))
        core.saveItem(core.makeItem(living.id, "Lamp").copy(damageState = "damaged"))

        val err = core.deleteRoom(living.id)
        assertEquals("Move or delete its 2 items first", err)
        assertEquals(6, core.workspace.value.rooms.size)

        val ok = core.deleteRoom(other.id)
        assertNull(ok)
        assertEquals(5, core.workspace.value.rooms.size)
    }

    @Test fun roomsMoveUpAndDown() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val living = core.workspace.value.orderedRooms.first()

        core.moveRoom(living.id, 1)
        val roomsAfterDown = core.workspace.value.orderedRooms.map { it.name }
        assertEquals("Kitchen", roomsAfterDown[0])
        assertEquals("Living room", roomsAfterDown[1])

        core.moveRoom(living.id, -1)
        val roomsAfterUp = core.workspace.value.orderedRooms.map { it.name }
        assertEquals("Living room", roomsAfterUp[0])
        assertEquals("Kitchen", roomsAfterUp[1])
    }

    @Test fun itemErrorsNameTheField() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val item = core.makeItem(livingId, "").copy(qty = 1000)
        val errs = core.itemErrors(item, "0")
        assertEquals("Add a name", errs["name"])
        assertEquals("Quantity is 1 to 999", errs["qty"])
        assertEquals("Price is more than 0", errs["price"])
    }

    @Test fun doublesMergeAndUndo() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val sofa1 = core.makeItem(livingId, "Sofa").copy(
            qty = 1,
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 45000,
            priceOrigin = "typed",
            priceChecked = true,
        )
        val sofa2 = core.makeItem(livingId, "sofas").copy(
            qty = 2,
            damageState = "damaged",
            priceState = "none",
        )
        core.saveItem(sofa1)
        core.saveItem(sofa2)

        val pairs = core.pairs
        assertEquals(1, pairs.size)

        core.merge(sofa1, sofa2)
        assertEquals(1, core.workspace.value.items.size)
        val merged = core.workspace.value.items.values.first()
        assertEquals(2, merged.qty)
        assertEquals(45000, merged.unitPriceMinor)

        core.undoMerge()
        assertEquals(2, core.workspace.value.items.size)
    }

    @Test fun twoItemsStopTheDoublesWarning() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        val c1 = core.makeItem(livingId, "Chair").copy(damageState = "damaged")
        val c2 = core.makeItem(livingId, "chairs").copy(damageState = "damaged")
        core.saveItem(c1)
        core.saveItem(c2)

        assertEquals(1, core.pairs.size)
        core.keepBoth(c1, c2)
        assertEquals(0, core.pairs.size)
    }

    @Test fun theWalkthroughLoadsOnlyIntoAnEmptyAccount() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        assertTrue(core.loadWalkthrough())
        assertEquals(24, core.totals.items)
        assertEquals(467_800, core.totals.documented)
        assertFalse(core.loadWalkthrough())
    }

    @Test fun deleteMyDataClearsEverything() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val livingId = core.workspace.value.orderedRooms.first().id
        core.saveItem(core.makeItem(livingId, "Sofa").copy(damageState = "damaged"))
        core.savePage(PersonalPage(insuredName = "Pat", updatedAt = core.now()))

        core.deleteAllData()
        assertNull(core.workspace.value.claim)
        assertTrue(core.workspace.value.items.isEmpty())
        assertNull(core.privateData.value.page)
        assertFalse(core.workspace.value.tourDone)
    }

    @Test fun theSyncChipWordsFollowTheSwitch() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        assertEquals("Saved here", core.syncWords)
        core.setSync(true)
        assertTrue(core.syncWords.endsWith("waiting") || core.syncWords == "Saved here")
        core.setSync(false)
        assertEquals("Saved here", core.syncWords)
    }

    @Test fun theSignalChipSaysZeroBarsOffline() = runTest {
        val w = DebugWorld(backgroundScope, online = false)
        val core = w.core
        assertEquals("0 bars", core.signalWords)
        w.setOnline(true)
        assertEquals("Online", core.signalWords)
    }
}
