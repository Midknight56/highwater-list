package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Every record written to the cloud must fit its shared schema. */
class CloudRecordsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun cloudShapeValidatesAllFiveRecordTypes() {
        val claim = StoreJson.encodeToJsonElement(
            Claim.serializer(),
            Claim(
                id = Core.CLAIM_ID,
                lossDate = "2026-11-17",
                cause = "flood",
                currency = "USD",
                currencyPlaces = 2,
                homeKind = "house",
                createdAt = "2026-11-17T18:00:00.000Z",
                updatedAt = "2026-11-17T18:00:00.000Z",
            )
        ).jsonObject
        val room = StoreJson.encodeToJsonElement(
            Room.serializer(),
            Room(
                id = "00000000-0000-4000-8000-000000000002",
                name = "Living room",
                kind = "living_room",
                order = 0,
                createdAt = "2026-11-17T18:00:00.000Z",
                updatedAt = "2026-11-17T18:00:00.000Z",
            )
        ).jsonObject
        val item = StoreJson.encodeToJsonElement(
            Item.serializer(),
            Item(
                id = "00000000-0000-4000-8000-000000000003",
                roomId = "00000000-0000-4000-8000-000000000002",
                name = "Sofa",
                qty = 1,
                damageState = "damaged",
                priceState = "confirmed",
                unitPriceMinor = 45000,
                priceOrigin = "typed",
                priceChecked = true,
                createdAt = "2026-11-17T18:00:00.000Z",
                updatedAt = "2026-11-17T18:00:00.000Z",
            )
        ).jsonObject
        val card = StoreJson.encodeToJsonElement(
            RuleCard.serializer(),
            RuleCard(
                id = "00000000-0000-4000-8000-000000000004",
                kind = "sub_limit",
                title = "Jewelry",
                inUse = true,
                amountMinor = 150000,
                scope = "whole_claim",
                scopeConfirmed = true,
                createdAt = "2026-11-17T18:00:00.000Z",
                updatedAt = "2026-11-17T18:00:00.000Z",
            )
        ).jsonObject
        val job = buildJsonObject {
            put("id", "00000000-0000-4000-8000-000000000005")
            put("schema_version", 1)
            put("kind", "booklet")
            put("state", "queued")
            put("device_id", "00000000-0000-4000-8000-000000000006")
            put("payload_ref", "work/00000000-0000-4000-8000-000000000007")
            put("payload_bytes", 1000)
            put("attempts", 0)
            put("model_index", 0)
            put("next_try_at", JsonNull)
            put("last_error", JsonNull)
            put("created_at", "2026-11-17T18:00:00.000Z")
            put("updated_at", "2026-11-17T18:00:00.000Z")
        }

        listOf(
            "claim" to claim,
            "room" to room,
            "item" to item,
            "rule_card" to card,
            "job" to job
        ).forEach { (kind, json) ->
            when (val res = CloudShape.shape(kind, json)) {
                is CloudShape.Result.Bad -> fail("Schema validation failed for $kind: ${res.problems}")
                is CloudShape.Result.Ok -> Unit
            }
        }
    }

    @Test fun aWholeClaimFitsTheSchemas() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        assertTrue(core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        val roomId = core.workspace.value.rooms.keys.first()
        val item = core.makeItem(roomId, "Leather sofa").copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 85000,
            priceOrigin = "typed",
            priceChecked = true,
        )
        assertTrue(core.saveItem(item))
        val card = RuleCard(
            id = core.newId(),
            kind = "sub_limit",
            title = "Jewelry",
            inUse = true,
            amountMinor = 150000,
            scope = "whole_claim",
            scopeConfirmed = true,
            createdAt = core.now(),
            updatedAt = core.now(),
        )
        assertTrue(core.saveRuleCard(card))

        val keys = core.workspace.value.unsynced
        assertTrue(keys.any { it.startsWith("claim") })
        assertTrue(keys.any { it.startsWith("room/") })
        assertTrue(keys.any { it.startsWith("item/") })
        assertTrue(keys.any { it.startsWith("rule_card/") })

        val bad = keys.mapNotNull { k ->
            (core.cloudRecord("uid-test", k) as? Core.CloudRecord.Bad)?.let { "$k: ${it.problems}" }
        }
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    @Test fun aRefusedRecordStaysOnTheDeviceAndIsNamed() = runTest {
        val w = DebugWorld(backgroundScope, signedIn = true)
        val core = w.core
        core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val roomId = core.workspace.value.rooms.keys.first()
        // Invalid item: qty = 0 (schema requires minimum 1)
        val badItem = core.makeItem(roomId, "Broken Lamp").copy(
            id = core.newId(),
            qty = 0,
            damageState = "damaged"
        )
        core.save({ ws ->
            ws.copy(items = ws.items + (badItem.id to badItem))
        }, "item/${badItem.id}")

        core.syncNow()
        assertTrue("item/${badItem.id}" in core.workspace.value.unsynced, "bad record stays unsynced")
        val problems = core.syncProblems.value["item/${badItem.id}"]
        assertTrue(problems != null && problems.isNotEmpty(), "problems named")
        assertTrue(problems.any { it.contains("qty") }, "problem mentions qty")
    }
}
