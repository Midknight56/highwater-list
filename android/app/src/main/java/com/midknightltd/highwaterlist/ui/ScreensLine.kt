package com.midknightltd.highwaterlist.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.keep
import com.midknightltd.highwaterlist.logic.plainRow

/**
 * S6 Typed line: a few typed words in, rows out.
 */
@Composable
fun LineScreen(
    core: Core,
    roomId: String,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var proposalIds by remember { mutableStateOf<List<String>>(emptyList()) }

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        busy = true
        val p = plainRow(trimmed)
        val added = core.addProposals(
            listOf(p),
            roomId,
            source = "typed",
            madeBy = "line"
        )
        proposalIds = added.map { it.id }
        text = ""
        busy = false
    }

    ScreenFrame(
        title = "Type items",
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = "Done"
    ) {
        HintField(
            label = "What was here?",
            hint = "55 inch tv, 3 years old",
            text = text,
            onValueChange = { if (it.length <= 300) text = it },
            error = if (text.length > 300) "A line is up to 300 letters" else null
        )

        Text(
            text = "${text.length} of 300",
            style = Type.small,
            color = Tokens.p.secondText
        )

        if (busy) {
            ReadingMark(word = "Reading line")
        } else {
            SandbagButton(
                text = "Add",
                enabled = text.isNotBlank() && text.length <= 300,
                onClick = { submit() }
            )
        }

        if (proposalIds.isNotEmpty()) {
            SectionTitle(text = "Check each row")
            proposalIds.forEach { id ->
                val item = ws.item(id)
                if (item != null) {
                    CardBox(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text)
                                SourceChip(side = item.source)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                            ) {
                                SandbagButton(
                                    text = "Keep",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        core.keep(listOf(item.id), damageState = "damaged")
                                        proposalIds = proposalIds - item.id
                                    }
                                )
                                SandbagButton(
                                    text = "Drop",
                                    modifier = Modifier.weight(1f),
                                    kind = SandbagKind.Second,
                                    onClick = {
                                        core.drop(listOf(item.id))
                                        proposalIds = proposalIds - item.id
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
