package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class JourneysTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    private fun loadJourneys(): List<JsonObject> {
        val journeysDir = File(TestShared.dir, "fixtures/journeys")
        val files = journeysDir.listFiles { _, name -> name.endsWith(".json") }?.sortedBy { it.name } ?: emptyList()
        return files.map { file ->
            Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
        }
    }

    @Test
    fun testThereAre48JourneysWithLayers() {
        val all = loadJourneys()
        val ids = all.map { it.getValue("id").jsonPrimitive.content }.sorted()
        val expectedIds = (1..48).map { "R%02d".format(it) }
        assertEquals(expectedIds, ids)

        val allowedLayers = setOf("logic", "rules", "app", "platform")
        for (j in all) {
            val layer = j.getValue("layer").jsonPrimitive.content
            assertTrue("Journey ${j["id"]} layer $layer must be valid", allowedLayers.contains(layer))
        }
    }

    @Test
    fun testAllLogicJourneys() {
        val all = loadJourneys()
        val logicJourneys = all.filter { it.getValue("layer").jsonPrimitive.content == "logic" }

        for (j in logicJourneys) {
            val id = j.getValue("id").jsonPrimitive.content
            val data = j.getValue("data").jsonObject
            val check = data.getValue("check").jsonPrimitive.content

            when (check) {
                "personal_scan" -> {
                    val vObj = data.getValue("values").jsonObject
                    val values = PersonalValues(
                        insured_name = vObj["insured_name"]?.jsonPrimitive?.content,
                        address = vObj["address"]?.jsonPrimitive?.content,
                        policy_number = vObj["policy_number"]?.jsonPrimitive?.content,
                        claim_number = vObj["claim_number"]?.jsonPrimitive?.content,
                    )
                    val texts = data.getValue("texts").jsonArray.map { it.jsonPrimitive.content }
                    val exp = data.getValue("expect").jsonArray.map { it.jsonPrimitive.boolean }
                    val act = texts.map { personalHit(it, values) }
                    assertEquals("Check $id ($check)", exp, act)
                }
                "normalize_f2" -> {
                    val input = data.getValue("input").jsonObject
                    val exp = data.getValue("expect").jsonObject
                    assertEquals("Check $id ($check)", exp, normalizeF2(input))
                }
                "f2" -> {
                    val line = data.getValue("line").jsonPrimitive.content
                    val answers = data.getValue("answers").jsonArray.map { ansEl ->
                        ansEl.jsonArray.map { rowEl ->
                            val o = rowEl.jsonObject
                            LineRow(
                                name = o.getValue("name").jsonPrimitive.content,
                                qty = o.getValue("qty").jsonPrimitive.long,
                                cat = o.getValue("cat").jsonPrimitive.content,
                                age_years = o["age_years"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int },
                                room = o["room"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                            )
                        }
                    }
                    val exp = data.getValue("expect").jsonArray.map { it.jsonPrimitive.content }
                    val act = answers.map {
                        val r = checkF2(line, it, emptyList())
                        if (r.ok) "ok" else r.reason
                    }
                    assertEquals("Check $id ($check)", exp, act)
                }
                "caps" -> {
                    val unit = data.getValue("unit").jsonPrimitive.long
                    val qty = data.getValue("qty").jsonPrimitive.long
                    val rows = data.getValue("rows").jsonPrimitive.long
                    val exp = data.getValue("expect").jsonPrimitive.long
                    val total = rows * qty * unit
                    assertEquals("Check $id ($check) total", exp, total)
                    assertEquals("Check $id ($check) constants", listOf(UNIT_MAX, QTY_MAX, ROWS_MAX, CLAIM_MAX), listOf(unit, qty, rows, exp))
                    assertFalse("Check $id ($check) unit+1", parseMoney((unit + 1).toString(), 0).ok)
                }
                "money" -> {
                    for (cEl in data.getValue("cases").jsonArray) {
                        val c = cEl.jsonArray
                        val text = c[0].jsonPrimitive.content
                        val places = c[1].jsonPrimitive.int
                        val expMinor = if (c[2] is JsonNull) null else c[2].jsonPrimitive.long
                        val r = parseMoney(text, places)
                        val actMinor = if (r.ok) r.minor else null
                        assertEquals("Check $id ($check) text $text", expMinor, actMinor)
                    }
                    if (data.containsKey("amount_in_quote")) {
                        for (qEl in data.getValue("amount_in_quote").jsonArray) {
                            val q = qEl.jsonArray
                            val amountText = q[0].jsonPrimitive.content
                            val quote = q[1].jsonPrimitive.content
                            val expBool = q[2].jsonPrimitive.boolean
                            assertEquals("Check $id ($check) quote $quote", expBool, amountInQuote(amountText, quote))
                        }
                    }
                }
                "totals" -> {
                    val rows = data.getValue("rows").jsonArray.map { rowEl ->
                        val o = rowEl.jsonObject
                        SimplePricedRow(
                            qty = o.getValue("qty").jsonPrimitive.long,
                            confirmed = o.getValue("confirmed").jsonPrimitive.boolean,
                            price_state = o.getValue("price_state").jsonPrimitive.content,
                            unit_price_minor = o["unit_price_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            est_low_minor = o["est_low_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            est_high_minor = o["est_high_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            price_checked = o["price_checked"]?.jsonPrimitive?.boolean ?: false,
                        )
                    }
                    val expEstimated = data.getValue("expect").jsonObject.getValue("estimated").jsonPrimitive.long
                    assertEquals("Check $id ($check)", expEstimated, totals(rows).estimated)
                }
                "offer_flat" -> {
                    val rows: List<EligibleOffer> = data.getValue("rows").jsonArray.map { rowEl ->
                        val o = rowEl.jsonObject
                        SimpleEligibleOffer(
                            line = o.getValue("line").jsonPrimitive.long,
                            paid = o.getValue("paid").jsonPrimitive.long,
                        )
                    }
                    val exp = data.getValue("expect").jsonPrimitive.boolean
                    assertEquals("Check $id ($check)", exp, flatFlag(rows))
                }
                "quote" -> {
                    val pages = data.getValue("pages").jsonArray.map { pEl ->
                        val o = pEl.jsonObject
                        SentPage(
                            page = o.getValue("page").jsonPrimitive.int,
                            text = o.getValue("text").jsonPrimitive.content,
                        )
                    }
                    val quote = data.getValue("quote").jsonPrimitive.content
                    val expFound = data.getValue("expect").jsonObject.getValue("found").jsonPrimitive.boolean
                    assertEquals("Check $id ($check)", expFound, findQuote(pages, quote).found)
                }
                "proof_due" -> {
                    val cards = data.getValue("cards").jsonArray.map { it.jsonObject }
                    val proofDates = cards.filter { it.getValue("deadline_task").jsonPrimitive.content == "proof_of_loss" }
                        .map { it.getValue("due").jsonPrimitive.content }
                        .sorted()
                    val exp = data.getValue("expect").jsonPrimitive.content
                    assertEquals("Check $id ($check)", exp, proofDates.firstOrNull())
                }
                "csv_guard" -> {
                    val name = data.getValue("name").jsonPrimitive.content
                    val expectCell = data.getValue("expect_cell").jsonPrimitive.content
                    val actualCell = "\"${guard(name).replace("\"", "\"\"")}\""
                    assertEquals("Check $id ($check)", expectCell, actualCell)
                }
                "csv_order" -> {
                    val rooms = data.getValue("rooms").jsonArray.map { rEl ->
                        val o = rEl.jsonObject
                        CsvRoom(
                            id = o.getValue("id").jsonPrimitive.content,
                            name = o.getValue("name").jsonPrimitive.content,
                            order = o.getValue("order").jsonPrimitive.int,
                        )
                    }
                    val items = data.getValue("items").jsonArray.map { iEl ->
                        val i = iEl.jsonObject
                        CsvItem(
                            id = i.getValue("id").jsonPrimitive.content,
                            room_id = i.getValue("room_id").jsonPrimitive.content,
                            name = i.getValue("name").jsonPrimitive.content,
                            brand_model = i["brand_model"]?.jsonPrimitive?.content ?: "",
                            qty = i.getValue("qty").jsonPrimitive.long,
                            category = i.getValue("category").jsonPrimitive.content,
                            age_years = i["age_years"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int },
                            condition = i["condition"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                            damage_state = i["damage_state"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                            damage_note = i["damage_note"]?.let { if (it is JsonNull) "" else it.jsonPrimitive.content } ?: "",
                            unit_price_minor = i["unit_price_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            price_state = i["price_state"]?.jsonPrimitive?.content ?: "none",
                            est_low_minor = i["est_low_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            est_high_minor = i["est_high_minor"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            price_origin = i["price_origin"]?.jsonPrimitive?.content ?: "",
                            price_checked = i["price_checked"]?.jsonPrimitive?.boolean ?: false,
                            confirmed = i["confirmed"]?.jsonPrimitive?.boolean ?: false,
                            photo_ids = i["photo_ids"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                            created_at = i.getValue("created_at").jsonPrimitive.content,
                        )
                    }
                    val expectNames = data.getValue("expect_names").jsonArray.map { it.jsonPrimitive.content }
                    val actualNames = exportRows(items, rooms).map { it.name }
                    assertEquals("Check $id ($check)", expectNames, actualNames)
                }
                "ready" -> {
                    val items = emptyList<ReadyItem>()
                    val pairs = data.getValue("pairs").jsonPrimitive.int
                    val res = readyCheck(items, pairs)
                    val exp = data.getValue("expect").jsonObject
                    assertEquals("Check $id ($check) ready", exp.getValue("ready").jsonPrimitive.boolean, res.ready)
                    assertEquals("Check $id ($check) empty", exp.getValue("empty").jsonPrimitive.boolean, res.empty)
                }
                "f8" -> {
                    val sent = data.getValue("sent").jsonArray.map { it.jsonPrimitive.int }
                    val answers = data.getValue("answers").jsonArray.map { ansEl ->
                        ansEl.jsonArray.map { oEl ->
                            val o = oEl.jsonObject
                            PriceEntry(
                                n = o.getValue("n").jsonPrimitive.int,
                                low = o["low"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                                high = o["high"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                            )
                        }
                    }
                    val exp = data.getValue("expect").jsonArray.map { it.jsonPrimitive.content }
                    val act = answers.map {
                        val r = checkF8(sent, it, 2)
                        if (r.ok) "ok" else r.reason
                    }
                    assertEquals("Check $id ($check)", exp, act)
                }
                else -> {
                    throw IllegalArgumentException("Unknown check $check in journey $id")
                }
            }
        }
    }
}
