package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.deviceReady
import com.midknightltd.highwaterlist.data.setTourDone

/**
 * S1 Tour (first run only): three cards.
 * Who it is for, what to do, what leaves.
 */
@Composable
fun TourScreen(
    core: Core,
    nav: NavState,
    initialCard: Int = 0,
    modifier: Modifier = Modifier
) {
    var card by remember { mutableIntStateOf(initialCard) }
    val deviceModel = core.deviceReady

    androidx.compose.runtime.LaunchedEffect(Unit) { core.telemetry.log("tour_start", mapOf("skipped" to "0")) }

    fun finishTour() {
        core.setTourDone(true)
        core.telemetry.log("tour_end", mapOf("skipped" to if (card < 2) "1" else "0"))
        if (core.workspace.value.claim == null) {
            nav.replace(Screen.Setup)
        } else {
            nav.replace(Screen.Main(MainTab.List))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
    ) {
        // Skip Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge, vertical = Tokens.inner),
            horizontalArrangement = Arrangement.End
        ) {
            QuietButton(text = S("common.skip"), onClick = { finishTour() })
        }

        // Card Content
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.edge),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (card) {
                0 -> {
                    TourWetRoom(modifier = Modifier.padding(bottom = Tokens.gap * 2))
                    Text(
                        text = S("tour.1.title"),
                        style = Type.title,
                        color = Tokens.p.text,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(Tokens.gap))
                    Text(
                        text = S("tour.1.line"),
                        style = Type.body,
                        color = Tokens.p.secondText,
                        textAlign = TextAlign.Center
                    )
                }
                1 -> {
                    TourPhotoRows(device = deviceModel, modifier = Modifier.padding(bottom = Tokens.gap * 2))
                    Text(
                        text = S("tour.2.title"),
                        style = Type.title,
                        color = Tokens.p.text,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(Tokens.gap))
                    Text(
                        text = if (deviceModel) S("tour.2.line_model") else S("tour.2.line_none"),
                        style = Type.body,
                        color = Tokens.p.secondText,
                        textAlign = TextAlign.Center
                    )
                }
                else -> {
                    TourTwoBoxes(modifier = Modifier.padding(bottom = Tokens.gap * 2))
                    Text(
                        text = S("tour.3.title"),
                        style = Type.title,
                        color = Tokens.p.text,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(Tokens.gap))
                    Text(
                        text = S("tour.3.line"),
                        style = Type.body,
                        color = Tokens.p.secondText,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Page indicator dots
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Tokens.gap)
                .semantics { contentDescription = "${card + 1} / 3" },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0..2) {
                val isCurrent = i == card
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = if (isCurrent) 24.dp else 10.dp, height = 10.dp)
                        .clip(CircleShape)
                        .background(if (isCurrent) Tokens.p.main else Tokens.p.line)
                )
            }
        }

        // Action button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge)
                .padding(bottom = Tokens.edge)
        ) {
            SandbagButton(
                text = if (card == 2) S("common.start") else S("common.next"),
                onClick = {
                    if (card == 2) {
                        finishTour()
                    } else {
                        card++
                    }
                }
            )
        }
    }
}
