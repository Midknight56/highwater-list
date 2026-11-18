package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class CsvTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testWalkthroughCsvEqualsGoldenByteForByte() {
        val w = TestShared.fixture("walkthrough/claim.json")
        val places = w.getValue("claim").jsonObject.getValue("currency_places").jsonPrimitive.int

        val rooms = w.getValue("rooms").jsonArray.map { rEl ->
            val r = rEl.jsonObject
            CsvRoom(
                id = r.getValue("id").jsonPrimitive.content,
                name = r.getValue("name").jsonPrimitive.content,
                order = r.getValue("order").jsonPrimitive.int,
            )
        }

        val items = w.getValue("items").jsonArray.map { iEl ->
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

        val labelsJson = Shared.json("tables/labels.json").jsonObject
        fun mapOfObj(key: String): Map<String, String> {
            return labelsJson.getValue(key).jsonObject.entries.associate { (k, v) -> k to v.jsonPrimitive.content }
        }
        val labels = Labels(
            category = mapOfObj("category"),
            condition = mapOfObj("condition"),
            damage_state = mapOfObj("damage_state"),
            price_is = mapOfObj("price_is"),
            yes_no = mapOfObj("yes_no"),
        )

        val csvOutput = buildCsv(items, rooms, places, labels)
        val goldenBytes = File(System.getProperty("shared.dir", "../shared"), "fixtures/logic/walkthrough.csv").readBytes()
        val madeBytes = csvOutput.toByteArray(Charsets.UTF_8)
        assertArrayEquals(goldenBytes, madeBytes)
    }

    @Test
    fun testFormulaGuard() {
        val inputs = listOf("=SUM(A1)", "+1", "-2", "@x", "\tx", "Sofa")
        val expected = listOf("'=SUM(A1)", "'+1", "'-2", "'@x", "'\tx", "Sofa")
        assertEquals(expected, inputs.map { guard(it) })
    }

    @Test
    fun testExportName() {
        assertEquals("highwater-list-2026-11-17.csv", exportName("2026-11-17", "csv"))
        assertEquals("highwater-list-2026-11-17-letter.pdf", exportName("2026-11-17", "letter"))
        assertEquals(
            "highwater-list-2026-11-17 (3).pdf",
            exportName(
                "2026-11-17",
                "pdf",
                listOf("highwater-list-2026-11-17.pdf", "highwater-list-2026-11-17 (2).pdf")
            )
        )
    }

    @Test
    fun testExportRows() {
        val rooms = listOf(
            CsvRoom(id = "r2", name = "Kitchen", order = 1),
            CsvRoom(id = "r1", name = "Living", order = 0),
        )
        val items = listOf(
            CsvItem(id = "i3", room_id = "r1", name = "Item 3", qty = 1, category = "furniture", confirmed = true, created_at = "2026-11-17T12:00:01Z"),
            CsvItem(id = "i1", room_id = "r1", name = "Item 1", qty = 1, category = "furniture", confirmed = true, created_at = "2026-11-17T12:00:00Z"),
            CsvItem(id = "i2", room_id = "r2", name = "Item 2", qty = 1, category = "furniture", confirmed = true, created_at = "2026-11-17T12:00:00Z"),
            CsvItem(id = "i4", room_id = "r1", name = "Item 4", qty = 1, category = "furniture", confirmed = false, created_at = "2026-11-17T11:00:00Z"),
        )
        val exported = exportRows(items, rooms)
        assertEquals(listOf("i1", "i3", "i2"), exported.map { it.id })
    }
}
