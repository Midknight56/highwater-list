package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.logic.bytesText

/**
 * S21 What goes up, read only: what this install sent to the cloud (the kit's payload log, last 50) with byte totals,
 * and what list sync sends. [ask] opens the two cloud questions first (from More, Cloud help).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ScreensWhatGoesUp(
    core: Core,
    onBack: () -> Unit,
    ask: Boolean = false,
) {
    val ws by core.workspace.collectAsState()
    var tab by remember { mutableStateOf("model") }
    var asking by remember { mutableStateOf(ask) }
    val log = remember(ws) { core.whatGoesUp.log.entries().reversed() }
    val sent = remember(ws) { core.whatGoesUp.log.sentBytes() }
    val kept = ws.photos.values.sumOf { it.originalBytes }

    ScreenFrame(
        title = S("up.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            // Opened from More's Continue: the last Continue goes back to More, as web does (go('more')).
            if (asking) CardBox { CloudQuestions(core) { asking = false; if (ask) onBack() } }

            ChoiceRow(
                label = S("up.title"),
                options = listOf("model" to S("up.tab_model"), "sync" to S("up.tab_sync")),
                selected = tab,
                onSelect = { tab = it },
            )

            if (tab == "model") {
                CardBox {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        Text(text = S("up.sent_total", "n" to bytesText(sent)), style = AppType.money, color = AppTheme.pal.text, modifier = Modifier.testTag("up-sent"))
                        Text(text = S("up.kept_total", "n" to bytesText(kept)), style = AppType.body, color = AppTheme.pal.text)
                        Text(text = S("up.content_size"), style = AppType.small, color = AppTheme.pal.secondText)
                    }
                }
                log.forEach { e ->
                    CardBox {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            // The size sits beside the feature's name, or under it when both do not fit on one line.
                            androidx.compose.foundation.layout.FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = featureWords(e.feature), style = AppType.bodyBold, color = AppTheme.pal.text, modifier = Modifier.padding(end = Tokens.gap))
                                Text(text = bytesText(e.bytes.toLong()), style = AppType.money, color = AppTheme.pal.secondText)
                            }
                            Text(text = Format.clock(e.at), style = AppType.small, color = AppTheme.pal.secondText)
                            Text(text = e.text, style = AppType.small, color = AppTheme.pal.text, maxLines = 6)
                        }
                    }
                }
            } else {
                CardBox {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        Text(text = S("up.sync_line"), style = AppType.body, color = AppTheme.pal.text)
                        listOf(
                            "rooms" to ws.rooms.size,
                            "items" to ws.items.size,
                            "cards" to ws.ruleCards.size,
                        ).forEach { (k, n) ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(text = k, style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.weight(1f))
                                Text(text = n.toString(), style = AppType.money, color = AppTheme.pal.text)
                            }
                        }
                    }
                }
            }
        }
    }
}
