package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class AiChecksTest {
    @Test
    fun phoneLineKeepsOnlyNamedItems() {
        for (line in listOf("no losses in the attic", "Nothing was damaged.", "no damage")) {
            assertEquals(F2Result(ok = true), checkF2(line, emptyList(), emptyList(), device = true))
        }
        fun row(name: String) = LineRow(name, 1, "other")
        val items = listOf("nothing", "loss", "losses", "damage", "sofa", "Nothing Phone 2").map(::row)
        val mixed = checkF2("nothing lost but the sofa and Nothing Phone 2 are soaked", items, emptyList(), device = true)
        assertEquals(listOf("sofa", "Nothing Phone 2"), mixed.rows.map { it.name })
        assertTrue(mixed.left.isEmpty())
        assertEquals(listOf("losses"), checkF2("no losses in the attic", listOf(row("losses")), emptyList()).rows.map { it.name })
    }

    @Test
    fun phoneLineIgnoresWholeLossNames() {
        val loss = listOf("water", "Flood", "floodwater", "mud", "sewage", "smoke", "fire", "rain", "agua", "inundación", "boue", "fumée")
        val things = listOf("water heater", "water softener", "fire pit", "smoke detector", "rain barrel")
        val names = loss + things
        val line = names.joinToString(", ")
        val items = names.map { LineRow(it, 1, "other") }
        assertEquals(things, checkF2(line, items, emptyList(), device = true).rows.map { it.name })
        assertEquals(names, checkF2(line, items, emptyList()).rows.map { it.name })
        assertEquals(F2Result(ok = true), checkF2("mud", listOf(LineRow("mud", 1, "other")), emptyList(), device = true))
    }

    @Test
    fun phoneLineLeavesConflictingCountsForReview() {
        val chair = LineRow("chair", 1, "other")
        for (count in listOf("dos", "tres", "deux", "trois", "vingt-deux", "veintidós", "a dozen")) {
            val line = "$count chairs"
            val device = checkF2(line, listOf(chair), emptyList(), device = true)
            assertEquals(F2Result(ok = true, dropped = 1, left = listOf(LeftRow("chair", 1, null, "qty"))), device)
            assertEquals(listOf("chair"), checkF2(line, listOf(chair), emptyList()).rows.map { it.name })
        }
        val line = "3 lamps, dos sillas, une table"
        val items = listOf(LineRow("lamps", 3, "other"), LineRow("sillas", 3, "other"), LineRow("table", 1, "other"))
        val out = checkF2(line, items, emptyList(), device = true)
        assertEquals(listOf("lamps", "table"), out.rows.map { it.name })
        assertEquals(listOf(LeftRow("sillas", 3, null, "qty")), out.left)
    }

    @Test
    fun phonePageBlanksCoverHeadings() {
        fun page(name: String, number: String, device: Boolean = true) =
            checkF5(PageAnswer(insured_name = name, policy_number = number), 2, device)
        for (heading in listOf("HOMEOWNER", "Tenant Policy Declarations", "Police d’assurance habitation", "Póliza de seguro")) {
            assertEquals(F5Result(PageForm(policy_number = "HB-1"), listOf("policy_number")), page(heading, "HB-1"))
        }
        assertEquals(PageForm(insured_name = "Sam Lee", policy_number = "778812"), page("Sam Lee", "778812").form)
        assertEquals(PageForm(insured_name = "HOMEOWNER", policy_number = "778812"), page("HOMEOWNER", "778812", device = false).form)
    }

    @Test
    fun policyAmountsRequireMatchingPrintedLabels() {
        fun amounts(contents: String, deductible: String): Pair<Long?, Long?> {
            val form = checkF5(PageAnswer(null, null, null, contents, deductible, null, null), 2).form
            return form.contents_limit_minor to form.deductible_minor
        }
        assertEquals(null to null, amounts("$320,000", "$1,000"))
        for (label in listOf("Dwelling", "Building", "Building and Contents")) {
            assertEquals(null to 100_000L, amounts("$label: $320,000", "Deductible: $1,000"))
        }
        for (peril in listOf("Wind/hail", "Hurricane", "Earthquake", "Water damage")) {
            assertEquals(5_000_000L to null, amounts("Personal property: $50,000", "$peril deductible: $5,000"))
        }
        assertEquals(5_000_000L to 100_000L, amounts("Contents limit: $50,000", "Deductible: $1,000"))
        assertEquals(5_000_000L to 100_000L, amounts("Personal Property .......... 50000.00", "All perils deductible 1000.00"))
        assertEquals(null to null, amounts("Contents: $50,000 / $320,000", "Deductible: 1000 2000"))
        assertEquals(null to null, amounts("Contents -50000", "Deductible - 1000"))
    }
    @Test
    fun onlyThePhoneCheckRefusesAClaimFromAnUncertainNote() {
        assertFalse(checkF3("The lamp is damaged.", "idk", "Lamp").ok)
        assertTrue(checkF3("The lamp is damaged.", "idk", "Lamp", deviceContext = false).ok)
    }
    @Test
    fun noteCannotChangeAnExplicitDamageDenial() {
        assertEquals("context", checkF3("The chair is damaged because my neighbor did it.", "my neighbor did it", "Chair").reason)
        for (words in listOf("fine, no damage", "Not damaged.", "still undamaged", "nothing wrong", "isn't damaged", "no visible damage")) {
            assertFalse(checkF3("The bike is damaged.", words, "Bike").ok)
        }
        assertFalse(checkF3("The bike is not damaged.", "not working, no power", "Bike").ok)
        assertTrue(checkF3("The bike is not only damaged but unusable.", "not only damaged but unusable", "Bike").ok)
        assertTrue(checkF3("The bike has no power.", "not working, no power", "Bike").ok)
    }
    @Test
    fun emptyItemNamesLeaveNoRows() {
        for ((line, name) in listOf("nothing was damaged in the garage" to "nothing", "none" to "None.", "n/a" to "n/a", "no damage" to "no damage")) {
            assertEquals(F2Result(ok = true, rows = emptyList(), dropped = 0, left = emptyList()),
                checkF2(line, listOf(LineRow(name, 1, "other")), emptyList()))
        }
        assertEquals("empty", checkF2("55 inch tv", emptyList(), emptyList()).reason)
        assertEquals(listOf(F2Row("Nothing Phone 2", 1, "other")),
            checkF2("Nothing Phone 2", listOf(LineRow("Nothing Phone 2", 1, "other")), emptyList()).rows)
    }

    @Test
    fun testRecordedMeasurementRowJoinsTv() {
        val result = checkF2("55 inch tv, 3 years old", listOf(
            LineRow("tv", 1, "electronics", age_years = 3),
            LineRow("55 inch", 1, "electronics"),
        ), emptyList())
        assertEquals(listOf(F2Row("55 inch tv", 1, "electronics", age_years = 3)), result.rows)
        assertEquals(emptyList<LeftRow>(), result.left)
    }

    @Test
    fun testMeasurementJoinsInTypedOrderAndLeavesOtherRowsAlone() {
        val result = checkF2("2 lamps and 55 inch tv, 3 years old", listOf(
            LineRow("lamp", 2, "lighting"),
            LineRow("55 inch", 1, "electronics"),
            LineRow("tv", 1, "electronics", age_years = 3),
            LineRow("pc", 1, "electronics"),
        ), emptyList())
        assertEquals(listOf(F2Row("lamp", 2, "lighting"), F2Row("55 inch tv", 1, "electronics", age_years = 3)), result.rows)
        assertEquals(listOf(LeftRow("pc", 1, null, "name")), result.left)
    }

    @Test
    fun testUnattachedMeasurementStaysVisibleInLeftOut() {
        val result = checkF2("55 inch, lamp", listOf(LineRow("55 inch", 1, "other"), LineRow("lamp", 1, "lighting")), emptyList())
        assertEquals(listOf(F2Row("lamp", 1, "lighting")), result.rows)
        assertEquals(listOf(LeftRow("55 inch", 1, null, "measurement")), result.left)
    }

    @Test
    fun testMeasurementVariantsAndAlreadySizedName() {
        for ((size, item) in listOf("1.5 litre" to "kettle", "12 kg" to "weight", "4 ft" to "ladder", "20 cm" to "plate", "3 gallons" to "bucket")) {
            val result = checkF2("$size $item", listOf(LineRow(item, 1, "other"), LineRow(size, 1, "other")), emptyList())
            assertEquals(listOf(F2Row("$size $item", 1, "other")), result.rows)
        }
        assertEquals(listOf(F2Row("55-inch tv", 1, "other")),
            checkF2("55-inch tv", listOf(LineRow("55 inch", 1, "other"), LineRow("55-inch tv", 1, "other")), emptyList()).rows)
        assertEquals(listOf(F2Row("55 inch", 1, "other")),
            checkF2("55 inch tv", listOf(LineRow("55 inch", 1, "other")), emptyList()).rows)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    private fun ai(name: String): JsonObject = TestShared.fixture("ai/$name.json")

    private fun answerJson(name: String, index: Int = 0): JsonObject {
        val rawText = ai(name).getValue("answers").jsonArray[index].jsonObject.getValue("text").jsonPrimitive.content
        return Json.parseToJsonElement(rawText).jsonObject
    }

    private fun stopWords(): List<String> {
        val s = Shared.json("tables/stop_words.json").jsonObject
        return s.getValue("photo_stop").jsonArray.map { it.jsonPrimitive.content }
    }

    private fun roomReminders(kind: String): List<BuiltinReminder> {
        val root = Shared.json("tables/room_reminders.json").jsonObject
        val roomsObj = root.getValue("rooms").jsonObject
        return roomsObj.getValue(kind).jsonArray.map {
            val o = it.jsonObject
            BuiltinReminder(
                name = o.getValue("name").jsonPrimitive.content,
                category = o.getValue("category").jsonPrimitive.content,
            )
        }
    }

    private val sampleRooms = listOf(
        RoomRef(id = "r1", name = "Living room", kind = "living_room"),
        RoomRef(id = "r2", name = "Kitchen", kind = "kitchen"),
    )

    @Test
    fun testNumbersInDigitsAndWords() {
        assertEquals(listOf(2, 2, 99), numbersIn("microwave 2 years, two bar stools, ninety nine cups"))
        assertEquals(listOf(55, 3), numbersIn("55 inch tv, 3 years old"))
        assertEquals(emptyList<Int>(), numbersIn("sofa"))
    }

    @Test
    fun testF1DropsStopListAndCaps() {
        val ans = answerJson("f1_good")
        val items = ans.getValue("items").jsonArray.map {
            val o = it.jsonObject
            PhotoRow(
                name = o.getValue("name").jsonPrimitive.content,
                qty = o.getValue("qty").jsonPrimitive.long,
                cat = o.getValue("cat").jsonPrimitive.content,
            )
        }
        val rows = checkF1(items, stopWords(), 8)
        val expected = ai("f1_good").getValue("expect").jsonObject.getValue("rows").jsonArray.map {
            listOf(it.jsonArray[0].jsonPrimitive.content, it.jsonArray[1].jsonPrimitive.long)
        }
        val actual = rows.map { listOf(it.name, it.qty) }
        assertEquals(expected, actual)

        val merged = checkF1(
            listOf(
                PhotoRow(name = "Mug", qty = 2, cat = "kitchenware"),
                PhotoRow(name = "mugs", qty = 3, cat = "kitchenware"),
                PhotoRow(name = "plate", qty = 1, cat = "kitchenware"),
            ),
            stopWords(),
            1,
        )
        assertEquals(listOf(PhotoRow(name = "Mug", qty = 5, cat = "kitchenware")), merged)

        val emptyAns = answerJson("f1_empty")
        val emptyItems = emptyAns.getValue("items").jsonArray.map {
            val o = it.jsonObject
            PhotoRow(
                name = o.getValue("name").jsonPrimitive.content,
                qty = o.getValue("qty").jsonPrimitive.long,
                cat = o.getValue("cat").jsonPrimitive.content,
            )
        }
        assertEquals(emptyList<PhotoRow>(), checkF1(emptyItems, stopWords(), 8))
    }

    private fun parseLineRows(json: JsonObject): List<LineRow> {
        return json.getValue("items").jsonArray.map {
            val o = it.jsonObject
            LineRow(
                name = o.getValue("name").jsonPrimitive.content,
                qty = o.getValue("qty").jsonPrimitive.long,
                cat = o.getValue("cat").jsonPrimitive.content,
                age_years = o["age_years"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.int },
                room = o["room"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.content },
            )
        }
    }

    @Test
    fun aSizeOrAnAgeReadAsTheCountIsOneThing() {
        fun qtys(line: String, name: String, read: Long) =
            checkF2(line, listOf(LineRow(name, read, "other", null, null)), sampleRooms).rows.map { it.qty }
        for ((line, read) in listOf("55 inch tv, 3 years old" to 55L, "55 inch tv, 3 years old" to 3L, "55\" tv" to 55L,
            "65in tv" to 65L, "55 in. tv" to 55L, "fifty five inch tv" to 55L)) {
            assertEquals("$line read $read", listOf(1L), qtys(line, "tv", read))
        }
        assertEquals(listOf(1L), qtys("3 seater sofa", "sofa", 3))
    }

    @Test
    fun aStatedCountStays() {
        fun qtys(line: String, name: String, read: Long) =
            checkF2(line, listOf(LineRow(name, read, "other", null, null)), sampleRooms).rows.map { it.qty }
        assertEquals(listOf(2L), qtys("2 55 inch tvs", "tvs", 2))
        assertEquals(listOf(3L), qtys("3 chairs, 3 years old", "chairs", 3))
        assertEquals(listOf(2L), qtys("2 in the loft: boxes", "boxes", 2))
        assertEquals(listOf(12L), qtys("12 in my garage: tyres", "tyres", 12))
        assertEquals(listOf(4L), qtys("four chairs", "chairs", 4))
    }

    @Test
    fun testF2() {
        // happy path
        val f2Good = ai("f2_good")
        val rGood = checkF2(f2Good.getValue("input").jsonObject.getValue("line").jsonPrimitive.content, parseLineRows(answerJson("f2_good")), sampleRooms)
        assertTrue(rGood.ok)
        val expRows = f2Good.getValue("expect").jsonObject.getValue("rows").jsonArray.map {
            val arr = it.jsonArray
            listOf(
                arr[0].jsonPrimitive.content,
                arr[1].jsonPrimitive.long,
                if (arr[2] is JsonNull) null else arr[2].jsonPrimitive.int,
            )
        }
        val actRows = rGood.rows.map { listOf(it.name, it.qty, it.age_years) }
        assertEquals(expRows, actRows)

        // room named
        val f2Named = ai("f2_room_named")
        val rNamed = checkF2(f2Named.getValue("input").jsonObject.getValue("line").jsonPrimitive.content, parseLineRows(answerJson("f2_room_named")), sampleRooms)
        assertTrue(rNamed.ok)
        assertEquals("Living room", rNamed.rows[0].room)
        assertEquals("r1", rNamed.rows[0].room_id)

        // invented item dropped
        val f2Inv = ai("t18_invented_item")
        val rInv = checkF2(f2Inv.getValue("input").jsonObject.getValue("line").jsonPrimitive.content, parseLineRows(answerJson("t18_invented_item")), sampleRooms)
        assertTrue(rInv.ok)
        val expInvRows = f2Inv.getValue("expect").jsonObject.getValue("rows").jsonArray.map {
            val arr = it.jsonArray
            listOf(
                arr[0].jsonPrimitive.content,
                arr[1].jsonPrimitive.long,
                if (arr[2] is JsonNull) null else arr[2].jsonPrimitive.int,
            )
        }
        assertEquals(expInvRows, rInv.rows.map { listOf(it.name, it.qty, it.age_years) })

        // R16b: a short name word from the line is kept, a short word not in the line is invented
        val f2Short = ai("f2_short_name")
        val rShort = checkF2(f2Short.getValue("input").jsonObject.getValue("line").jsonPrimitive.content, parseLineRows(answerJson("f2_short_name")), sampleRooms)
        val shortExp = f2Short.getValue("expect").jsonObject
        assertEquals(
            shortExp.getValue("rows").jsonArray.map { val arr = it.jsonArray; listOf(arr[0].jsonPrimitive.content, arr[1].jsonPrimitive.long, if (arr[2] is JsonNull) null else arr[2].jsonPrimitive.int) },
            rShort.rows.map { listOf(it.name, it.qty, it.age_years) },
        )
        assertEquals(
            shortExp.getValue("left").jsonArray.map { val o = it.jsonObject; LeftRow(o.getValue("name").jsonPrimitive.content, o.getValue("qty").jsonPrimitive.long, (o.getValue("age_years") as? JsonPrimitive)?.intOrNull, o.getValue("why").jsonPrimitive.content) },
            rShort.left,
        )

        // input is data
        val rData = checkF2("sofa", parseLineRows(answerJson("t11_input_is_data")), sampleRooms)
        assertFalse(rData.ok)
        assertEquals("empty", rData.reason)
        assertEquals(1, rData.dropped)

        // invented qty or age
        val baseRow = LineRow(name = "sofa", qty = 99, cat = "furniture", age_years = null, room = null)
        assertFalse(checkF2("sofa", listOf(baseRow.copy(qty = 99, age_years = null)), sampleRooms).ok)
        assertFalse(checkF2("sofa", listOf(baseRow.copy(qty = 1, age_years = 40)), sampleRooms).ok)
        assertTrue(checkF2("sofa", listOf(baseRow.copy(qty = 1, age_years = null)), sampleRooms).ok)

        // normalizeF2
        val inputObj = JsonObject(mapOf("items" to JsonArray(listOf(JsonObject(mapOf("name" to kotlinx.serialization.json.JsonPrimitive("lamp"), "qty" to kotlinx.serialization.json.JsonPrimitive(1), "cat" to kotlinx.serialization.json.JsonPrimitive("furniture")))))))
        val normalized = normalizeF2(inputObj)
        val firstItem = normalized.getValue("items").jsonArray[0].jsonObject
        assertEquals(JsonNull, firstItem["age_years"])
        assertEquals(JsonNull, firstItem["room"])

        val missingNameObj = JsonObject(mapOf("items" to JsonArray(listOf(JsonObject(mapOf("qty" to kotlinx.serialization.json.JsonPrimitive(1), "cat" to kotlinx.serialization.json.JsonPrimitive("furniture")))))))
        val normalizedMissing = normalizeF2(missingNameObj)
        assertNull(normalizedMissing.getValue("items").jsonArray[0].jsonObject["name"])

        // room that doesn't exist becomes null
        val rAttic = checkF2("lamp in the attic", listOf(LineRow(name = "lamp", qty = 1, cat = "furniture", age_years = null, room = "attic")), sampleRooms)
        assertTrue(rAttic.ok)
        assertNull(rAttic.rows[0].room)

        // plainRow
        val longStr = "x".repeat(100)
        val plain = plainRow(" $longStr ")
        assertEquals("x".repeat(80), plain.name)
        assertEquals(1L, plain.qty)
        assertEquals("other", plain.cat)
        assertEquals(longStr, plain.original_words)
    }

    @Test
    fun testF3() {
        val f3Good = ai("f3_good")
        val ans3 = f3Good.getValue("answers").jsonArray[0].jsonObject.getValue("text").jsonPrimitive.content
        val inp3 = f3Good.getValue("input").jsonObject
        assertTrue(checkF3(ans3, inp3.getValue("words").jsonPrimitive.content, inp3.getValue("name").jsonPrimitive.content).ok)

        val t24 = ai("t24_note_digits")
        val ans24 = t24.getValue("answers").jsonArray[0].jsonObject.getValue("text").jsonPrimitive.content
        val inp24 = t24.getValue("input").jsonObject
        val r24 = checkF3(ans24, inp24.getValue("words").jsonPrimitive.content, inp24.getValue("name").jsonPrimitive.content)
        assertFalse(r24.ok)
        assertEquals("digits", r24.reason)

        assertTrue(checkF3("The 55 inch tv got wet and will not turn on.", "wet, no power", "55 inch tv").ok)
        val rCurr = checkF3("The sofa got wet and is worth $400 less.", "wet", "sofa")
        assertFalse(rCurr.ok)
        assertEquals("currency", rCurr.reason)
    }

    @Test
    fun testF5() {
        val f5Good = ai("f5_good")
        val ansObj = answerJson("f5_good")
        val pageAns = PageAnswer(
            insured_name = ansObj["insured_name"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            address = ansObj["address"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            policy_number = ansObj["policy_number"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            contents_limit_text = ansObj["contents_limit_text"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            deductible_text = ansObj["deductible_text"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            period_start = ansObj["period_start"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            period_end = ansObj["period_end"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
        )
        val r5 = checkF5(pageAns, 2)
        val exp5 = f5Good.getValue("expect").jsonObject
        assertEquals(exp5.getValue("contents_limit_minor").jsonPrimitive.long, r5.form.contents_limit_minor)
        assertEquals(exp5.getValue("deductible_minor").jsonPrimitive.long, r5.form.deductible_minor)
        assertEquals(exp5.getValue("marks").jsonPrimitive.int, r5.marks.size)

        val swapped = pageAns.copy(period_start = "2027-06-01", period_end = "2026-06-01")
        val rSwapped = checkF5(swapped, 2)
        assertNull(rSwapped.form.period_start)
        assertNull(rSwapped.form.period_end)
    }

    @Test
    fun testF7() {
        val t25 = ai("t25_reminders")
        val suggestions = answerJson("t25_reminders").getValue("suggestions").jsonArray.map { it.jsonPrimitive.content }
        val names = t25.getValue("input").jsonObject.getValue("names").jsonArray.map { it.jsonPrimitive.content }
        val bathroomReminders = roomReminders("bathroom")

        val pills = checkF7(suggestions, names, emptyList(), bathroomReminders)
        assertEquals(Pill(name = "bath mat", source = "model", category = "bedding_linens"), pills[0])
        assertTrue(pills.size >= 3)
        assertEquals(1, pills.count { it.name == "bath mat" })
        assertTrue(pills.drop(1).all { it.source == "builtin" })
        assertFalse(pills.any { it.name.lowercase() == "towels" })

        val livingReminders = roomReminders("living_room")
        val pills2 = checkF7(listOf("2 lamps", "rug", "fan", "books"), emptyList(), listOf("fans"), livingReminders)
        assertEquals(listOf("rug", "books", "curtains"), pills2.map { it.name })
    }

    @Test
    fun testF8() {
        val f8Good = answerJson("f8_good")
        val entries = f8Good.getValue("estimates").jsonArray.map {
            val o = it.jsonObject
            PriceEntry(
                n = o.getValue("n").jsonPrimitive.int,
                low = o["low"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.long },
                high = o["high"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.long },
            )
        }
        val r8 = checkF8(listOf(1, 2), entries, 2)
        assertTrue(r8.ok)
        assertEquals(PriceRange(9000L, 18000L), r8.ranges[1])
        assertEquals(PriceRange(4000L, 9000L), r8.ranges[2])

        // t19 price ids mismatch
        val t19Entries = answerJson("t19_price_ids").getValue("estimates").jsonArray.map {
            val o = it.jsonObject
            PriceEntry(
                n = o.getValue("n").jsonPrimitive.int,
                low = o["low"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.long },
                high = o["high"]?.let { el -> if (el is JsonNull) null else el.jsonPrimitive.long },
            )
        }
        val r19 = checkF8(listOf(1, 2, 3), t19Entries, 2)
        assertFalse(r19.ok)
        assertEquals("ids", r19.reason)

        // R45
        fun e(n: Int, low: Long? = 10L, high: Long? = 20L) = PriceEntry(n, low, high)
        assertFalse(checkF8(listOf(1, 2), listOf(e(1), e(1)), 2).ok)
        assertFalse(checkF8(listOf(1, 2), listOf(e(1)), 2).ok)
        assertFalse(checkF8(listOf(1, 2), listOf(e(1), e(2), e(2, 30L, 40L)), 2).ok)

        val rWide = checkF8(
            listOf(1, 2, 3, 4),
            listOf(
                PriceEntry(1, 10L, 101L),
                PriceEntry(2, 20L, 10L),
                PriceEntry(3, null, null),
                PriceEntry(4, 10L, 100L),
            ),
            2,
        )
        assertTrue(rWide.ok)
        assertEquals(listOf(1, 2, 3), rWide.noPrice)
        assertEquals(listOf(4), rWide.ranges.keys.toList())

        val rCap = checkF8(listOf(1), listOf(PriceEntry(1, 100000L, 200000L)), 3)
        assertTrue(rCap.ok)
        assertEquals(listOf(1), rCap.noPrice)
    }

    @Test
    fun testMergeRows() {
        val a = MergeRow(
            id = "b",
            created_at = "2026-11-17T12:00:01.000Z",
            qty = 1,
            photo_ids = listOf("p2"),
            price_state = "estimate",
            unit_price_minor = null,
            est_low_minor = 20000,
            est_high_minor = 40000,
            price_origin = "cloud_estimate",
            price_checked = false,
        )
        val b = MergeRow(
            id = "a",
            created_at = "2026-11-17T12:00:00.000Z",
            qty = 2,
            photo_ids = listOf("p1"),
            price_state = "confirmed",
            unit_price_minor = 30000,
            price_origin = "typed",
            price_checked = true,
        )
        val res = mergeRows(a, b)
        val keep = res.keep
        assertEquals("a", keep.id)
        assertEquals("b", res.deleteId)
        assertEquals(2L, keep.qty)
        assertEquals("confirmed", keep.price_state)
        assertEquals(30000L, keep.unit_price_minor)
        assertEquals("typed", keep.price_origin)
        assertEquals(listOf("p1", "p2"), keep.photo_ids)
    }
}
