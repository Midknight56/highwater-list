package com.midknightltd.highwaterlist.logic

import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.Room
import com.midknightltd.highwaterlist.data.StoreJson
import com.midknightltd.hybridkit.guard.SchemaGuard
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.BeforeClass
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A J1 (16.A12): the journey fixture in shared/fixtures/review/journey.json, read the way the app reads records.
 * As web shared/logic/export.test.ts "journey fixture": schemas, totals, the sofa offer, the furniture limit, proof due.
 */
class JourneyFixtureTest {
    companion object {
        @BeforeClass @JvmStatic fun setUp() = TestShared.install()
    }

    private val j: JsonObject = TestShared.fixture("review/journey.json")
    private val expect = j.getValue("expect").jsonObject
    private val items: List<Item> = j.getValue("items").jsonArray.map { StoreJson.decodeFromJsonElement(Item.serializer(), it) }
    private fun num(o: JsonObject, k: String) = o.getValue(k).jsonPrimitive.long

    @Test fun j1PassesTheSchemas() {
        val guard = SchemaGuard { path -> Shared.text("schemas/$path") }
        val bad = j.getValue("rooms").jsonArray.flatMap { r -> guard.check("room.schema.json", r).errors.map { "room ${it.path} ${it.message}" } } +
            j.getValue("items").jsonArray.flatMap { i -> guard.check("item.schema.json", i).errors.map { "item ${it.path} ${it.message}" } }
        assertEquals(emptyList(), bad)
        assertEquals(num(expect, "rooms").toInt(), j.getValue("rooms").jsonArray.map { StoreJson.decodeFromJsonElement(Room.serializer(), it) }.size)
    }

    @Test fun j1Totals63000In3RowsAnd4Units() {
        val t = totals(items.map { it.toPricedRow() })
        assertEquals(listOf(num(expect, "documented"), num(expect, "estimated"), num(expect, "rows")), listOf(t.documented, t.estimated, t.items.toLong()))
        assertEquals(63000L, t.documented)
        assertEquals(num(expect, "units"), items.sumOf { it.qty.toLong() })
    }

    @Test fun j1SofaOffer35PercentAndNoFlatFlag() {
        val o = offerSummary(items.map { it.toOfferItem() })
        val sofa = o.rows.first { it.id == items[0].id }
        val so = expect.getValue("sofa_offer").jsonObject
        assertEquals(listOf<Any>(num(so, "difference"), so.getValue("cut_pct").jsonPrimitive.content, false), listOf<Any>(sofa.cut, sofa.cutPctText, o.flat))
        assertEquals("35.0", sofa.cutPctText)
    }

    @Test fun j1FurnitureLimitOverBy950() {
        val l = expect.getValue("furniture_limit").jsonObject
        val priced = items.map { val r = it.toPricedRow(); SimpleIdentifiedPricedRow(it.id, r.qty, r.confirmed, r.price_state, r.unit_price_minor, r.est_low_minor, r.est_high_minor, r.price_checked) }
        val r = limitListed(LimitCard("selected_items", l.getValue("item_ids").jsonArray.map { it.jsonPrimitive.content }, num(l, "amount")), priced)
        assertTrue(r != null)
        assertEquals(listOf<Any>(num(l, "listed"), num(l, "over"), "over"), listOf<Any>(r.listed, r.diff, r.status))
    }

    @Test fun j1ProofOfLossDue20261227() {
        val loss = j.getValue("claim").jsonObject.getValue("loss_date").jsonPrimitive.content
        val d = dueFor(DueInput("calendar_days", loss, 60, null), "2026-11-17")
        assertEquals(expect.getValue("proof_due").jsonPrimitive.content, d.due)
    }
}
