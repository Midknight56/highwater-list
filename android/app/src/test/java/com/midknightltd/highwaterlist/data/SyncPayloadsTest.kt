package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.core.SyncPayloads
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * What the Android sync sends to Firestore, one record of every kind plus the update the Walkthrough makes over a
 * synced claim, then every delete of Delete my data with the cloud copy, saved as shared/fixtures/sync-payloads/android.json. tools/rules-test/sync-payloads.test.ts replays
 * the file through the Firestore emulator with firebase/firestore.rules, so a write the rules refuse fails there.
 * Seen 18 Nov: times went up as Timestamps and every claim, room and item write was refused on the phone.
 * After a change to what the sync writes: run with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, then commit.
 */
@RunWith(RobolectricTestRunner::class)
class SyncPayloadsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val uid = "uid-test"
    private val order = listOf("claim", "room", "item", "rule_card", "card")
    private val collectionKind = mapOf("claim" to "claim", "room" to "room", "item" to "item", "rule_card" to "card", "card" to "card")

    /** The writes syncNow makes for the rows waiting now: the same order, cloudRecord, and the map FirestoreAccount sends. */
    private fun pending(core: Core): List<SyncPayloads.Write> =
        core.workspace.value.unsynced.sortedBy { order.indexOf(it.substringBefore('/')) } // as Core.syncNow
            .mapNotNull { k ->
                when (val r = core.cloudRecord(uid, k)) {
                    is Core.CloudRecord.Ok -> SyncPayloads.Write(collectionKind.getValue(k.substringBefore('/')), r.path, "set", cloudFields(r.data))
                    is Core.CloudRecord.Bad -> fail("$k does not fit its schema: ${r.problems}")
                    // A row gone from the phone: syncNow deletes it in the same place in the order (Core.cloudPath).
                    null -> {
                        val (type, id) = k.split('/').let { it[0] to it[1] }
                        val sub = mapOf("room" to "rooms", "item" to "items", "rule_card" to "cards", "card" to "cards")[type]
                        val claimId = core.workspace.value.claim?.id
                        if (sub == null || claimId == null) null
                        else SyncPayloads.Write(collectionKind.getValue(type), "users/$uid/claims/$claimId/$sub/$id", "delete", null)
                    }
                }
            }

    @Test fun theSavedPayloadsAreWhatTheSyncWritesNow() = runTest {
        // One account, in the order a person makes it: the claim is one fixed id, so every later claim write is an update.
        val w = DebugWorld(backgroundScope, signedIn = true)
        val core = w.core
        core.start()
        val writes = mutableListOf<SyncPayloads.Write>()
        suspend fun sync() {
            writes += pending(core)
            core.syncNow()
            assertEquals(emptySet(), core.workspace.value.unsynced, "the test account took every write")
        }
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        sync()
        // The Walkthrough over the synced claim (it loads only on an empty list): the claim is an update with the same
        // created_at and revision plus one, and its rooms and items are new.
        assertEquals(true, core.loadWalkthrough(), "the walkthrough loads")
        sync()
        val item = core.workspace.value.items.values.first()
        core.saveItem(item.copy(damageState = "damaged", priceState = "confirmed", unitPriceMinor = 85000, priceOrigin = "typed", priceChecked = true))
        core.saveRuleCard(RuleCard(id = core.newId(), kind = "sub_limit", title = "Jewelry", inUse = true, amountMinor = 150000, scope = "whole_claim", scopeConfirmed = true, createdAt = core.now(), updatedAt = core.now()))
        sync()
        assertEquals(setOf("claim", "room", "item", "card"), writes.map { it.kind }.toSet(), "one record of every kind")
        assertEquals(2, writes.count { it.kind == "claim" }, "the claim is made, then updated by the walkthrough")
        // Delete my data with the cloud copy: every delete the phone sends, in order (16.A4, as web deleteData).
        val before = w.account.log.size
        assertEquals(true, core.deleteMyData(cloud = true), "the cloud delete finished")
        val deletes = w.account.log.drop(before).map { d ->
            if (d.op == "set") return@map SyncPayloads.Write("deletion", d.path, "set", d.data)
            val p = d.path.removePrefix("users/$uid/claims/").split('/')
            val kind = if (p.size == 1) "claim" else mapOf("rooms" to "room", "items" to "item", "cards" to "card", "jobs" to "job").getValue(p[1])
            SyncPayloads.Write(kind, d.path, "delete", null)
        }
        assertEquals("claim", deletes.last().kind, "the claim goes last")
        writes += deletes

        val text = SyncPayloads.file("highwater-list", "android", writes, uid)
        val saved = File(System.getProperty("kit.fixtures") ?: "../../shared/fixtures", "sync-payloads/android.json")
        SyncPayloads.checkSaved(saved, text)?.let { fail(it) }
    }
}
