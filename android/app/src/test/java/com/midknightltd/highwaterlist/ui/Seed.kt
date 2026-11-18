package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.PersonalPage
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.addPhoto
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.data.setTourDone
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.logic.LineRow

object Seed {
    fun claim(core: Core) {
        core.startClaim("2026-11-17", "hurricane", "USD", 2, "house")
        core.setTourDone(true)
    }

    fun populated(core: Core): String {
        claim(core)
        val livingId = core.workspace.value.orderedRooms.first().id
        val kitchenId = core.workspace.value.orderedRooms[1].id
        val bedroomId = core.workspace.value.orderedRooms[2].id

        val photo = core.addPhoto(ByteArray(512) { 1 }, livingId)

        val sofa = core.makeItem(livingId, "Sofa", 1, "furniture", confirmed = true).copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 85000L,
            priceOrigin = "typed",
            priceChecked = true,
            photoIds = listOf(photo.id),
        )
        core.saveItem(sofa)

        val table = core.makeItem(livingId, "Coffee table", 1, "furniture", confirmed = true).copy(
            damageState = "destroyed",
            priceState = "confirmed",
            unitPriceMinor = 22000L,
            estLowMinor = 18000L,
            estHighMinor = 26000L,
            priceOrigin = "device_estimate",
            priceChecked = true,
            insurerPaidMinor = 15000L,
        )
        core.saveItem(table)

        val tv = core.makeItem(livingId, "Smart TV", 1, "appliances", confirmed = true).copy(
            damageState = "destroyed",
            priceState = "estimate",
            estLowMinor = 40000L,
            estHighMinor = 60000L,
            priceOrigin = "device_estimate",
            priceChecked = false,
        )
        core.saveItem(tv)

        core.addProposals(
            listOf(
                LineRow("Rug", 1, "other"),
                LineRow("Floor lamp", 1, "appliances"),
            ),
            livingId,
            source = "device",
            madeBy = "photo",
            photoIds = listOf(photo.id),
        )

        val microwave = core.makeItem(kitchenId, "Microwave", 1, "appliances", confirmed = true).copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 12000L,
            priceOrigin = "typed",
            priceChecked = true,
            ageYears = 3,
        )
        core.saveItem(microwave)

        val bed = core.makeItem(bedroomId, "Bed frame", 1, "furniture", confirmed = true).copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 45000L,
            priceOrigin = "typed",
            priceChecked = true,
        )
        core.saveItem(bed)

        val card1 = RuleCard(
            id = core.newId(),
            title = "Jewelry limit",
            kind = "sub_limit",
            amountMinor = 150000L,
            scope = "whole_claim",
            scopeConfirmed = true,
            quote = "We pay up to $1,500 for jewelry.",
            page = 14,
            inUse = true,
            createdAt = core.now(),
            updatedAt = core.now(),
        )
        core.saveRuleCard(card1)

        val card2 = RuleCard(
            id = core.newId(),
            title = "Proof of loss deadline",
            kind = "deadline",
            timingText = "60 days",
            dateMode = "calendar_days",
            deadlineTask = "proof_of_loss",
            scopeConfirmed = true,
            days = 60,
            countsFrom = "loss_date",
            quote = "Send your sworn proof of loss within 60 days.",
            page = 15,
            inUse = true,
            createdAt = core.now(),
            updatedAt = core.now(),
        )
        core.saveRuleCard(card2)

        val page = PersonalPage(
            insuredName = "Morgan Gale",
            address = "104 Ocean Drive",
            policyNumber = "HW-8842",
            claimNumber = "CLM-1002",
            contentsLimitMinor = 5000000L,
            deductibleMinor = 100000L,
            periodStart = null,
            periodEnd = null,
            updatedAt = core.now(),
        )
        core.savePage(page)

        return sofa.id
    }

    fun doubles(core: Core) {
        claim(core)
        val livingId = core.workspace.value.orderedRooms.first().id
        val item1 = core.makeItem(livingId, "Sofa", 1, "furniture", confirmed = true).copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 85000L,
            priceChecked = true,
        )
        val item2 = core.makeItem(livingId, "Sofa", 1, "furniture", confirmed = true).copy(
            damageState = "damaged",
            priceState = "confirmed",
            unitPriceMinor = 90000L,
            priceChecked = false,
        )
        core.saveItem(item1)
        core.saveItem(item2)
    }
}
