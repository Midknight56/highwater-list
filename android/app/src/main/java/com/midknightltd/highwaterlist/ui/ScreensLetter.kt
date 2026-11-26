package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.LetterIn
import com.midknightltd.highwaterlist.data.LetterOut
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.data.slotValues
import com.midknightltd.highwaterlist.data.totals
import com.midknightltd.highwaterlist.data.writeLetter
import com.midknightltd.highwaterlist.logic.fillSlots
import com.midknightltd.hybridkit.core.Side
import kotlinx.coroutines.launch

/** The asks the letter prompt and the standard letter know (web S16 has the same three). */
private val ASKS = listOf("advance" to "letter.advance", "adjuster_visit" to "letter.visit", "more_time" to "letter.time")

private fun originOf(out: LetterOut) = when {
    out.builtin -> "builtin"
    out.side == Side.CLOUD -> "cloud"
    else -> "device"
}

/**
 * S16 Letter: asks, "Write it" (F6, text held until its checks pass, the standard letter when they do not),
 * slots filled by code. A new draft never replaces the person's letter: "See it" shows both.
 */
@Composable
fun ScreensLetter(
    core: Core,
    onBack: () -> Unit,
) {
    val priv by core.privateData.collectAsState()
    val letter = priv.letter
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val asks = remember { mutableStateListOf<String>().apply { letter?.let { addAll(it.asks.filter { a -> ASKS.any { x -> x.first == a } }) } } }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<LetterOut?>(null) }
    var both by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun write(localOnly: Boolean = !core.gate.isReady, editAfter: Boolean = false) {
        val claim = core.claim ?: return
        busy = true
        note = null
        readJob = scope.launch {
            val t = core.totals
            val limit = core.page?.contentsLimitMinor
            val input = LetterIn(
                cause = S("cause.${claim.cause}").lowercase(),
                asks = asks.toList(),
                hasEstimates = t.estimates > 0,
                hasOverLimit = limit != null && t.documented + t.estimated > limit,
            )
            val out = core.writeLetter(input, localOnly)
            busy = false
            if (out.why == Why.STOPPED) return@launch
            if (out.builtin && out.why == Why.CHECKS) note = S("letter.standard")
            if (letter != null) {
                draft = out
                note = S("letter.new_draft")
            } else {
                core.saveLetter(out.body, input.asks, origin = originOf(out), model = out.model)
                if (editAfter) { editText = out.body; edit = true }
            }
        }
    }

    ScreenFrame(
        title = S("letter.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            ASKS.forEach { (key, word) ->
                val on = asks.contains(key)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Tokens.touch)
                        .clip(RoundedCornerShape(Tokens.corner))
                        .background(if (on) AppTheme.pal.main else AppTheme.pal.surface)
                        .border(Tokens.hairline, if (on) Color.Transparent else AppTheme.pal.line, RoundedCornerShape(Tokens.corner))
                        .clickable { if (on) asks.remove(key) else asks.add(key) }
                        .padding(horizontal = Tokens.gap, vertical = Tokens.inner)
                        .testTag("ask-$key"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
                ) {
                    Text(text = if (on) "✓" else "+", style = AppType.body, color = if (on) AppTheme.pal.mainText else AppTheme.pal.text)
                    Text(text = S(word), style = AppType.body, color = if (on) AppTheme.pal.mainText else AppTheme.pal.text)
                }
            }

            ReadModelCard(
                core,
                onType = {
                    if (letter != null) { both = false; editText = letter.body; edit = true }
                    else if (!busy) write(localOnly = true, editAfter = true)
                },
                onCloud = { write(localOnly = false) },
                cloudEnabled = !busy,
            )
            if (busy) {
                ReadingMark(word = S("common.writing"), onStop = { readJob?.cancel(); busy = false })
            } else {
                SandbagButton(text = if (letter != null) S("common.retry") else S("letter.write"), primary = true, modifier = Modifier.testTag("letter-write"), onClick = { write() })
            }
            note?.let { Text(text = it, style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("letter-note")) }

            val d = draft
            if (d != null && !both) SandbagButton(text = S("letter.see"), primary = false, onClick = { both = true })
            if (both && d != null && letter != null) {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        SectionTitle(S("letter.keep_mine"))
                        Text(text = fillSlots(letter.body, core.slotValues()), style = AppType.body, color = AppTheme.pal.text)
                        SandbagButton(text = S("letter.keep_mine"), primary = false, onClick = { draft = null; both = false })
                    }
                }
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        SectionTitle(S("letter.use_draft"))
                        if (!d.builtin) SourceChip(side = originOf(d))
                        Text(text = fillSlots(d.body, core.slotValues()), style = AppType.body, color = AppTheme.pal.text)
                        SandbagButton(text = S("letter.use_draft"), primary = true, onClick = {
                            core.saveLetter(d.body, asks.toList(), origin = originOf(d), model = d.model)
                            draft = null
                            both = false
                        })
                    }
                }
            }

            if (letter != null && !both) {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        if (letter.origin != "builtin") SourceChip(side = letter.origin)
                        if (edit) {
                            val lost = Regex("\\{\\{[A-Z_]+\\}\\}").findAll(letter.body).map { it.value }.filter { it !in editText }.toList()
                            TextField(
                                value = editText,
                                onValueChange = { editText = it },
                                textStyle = AppType.body,
                                modifier = Modifier.fillMaxWidth(),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                ),
                            )
                            if (lost.isNotEmpty()) ErrorLine(text = lost.joinToString(" "))
                            SandbagButton(
                                text = S("common.save"),
                                primary = true,
                                enabled = lost.isEmpty() && editText != letter.body,
                                onClick = {
                                    core.saveLetter(editText, letter.asks, origin = letter.origin, model = letter.model, edited = true)
                                    edit = false
                                },
                            )
                        } else {
                            Text(text = fillSlots(letter.body, core.slotValues()), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("letter-body"))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                                SandbagButton(text = S("letter.edit"), primary = false, modifier = Modifier.weight(1f), onClick = { editText = letter.body; edit = true })
                                SandbagButton(
                                    text = S("gate.copy"),
                                    primary = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        clipboard.setText(AnnotatedString(fillSlots(letter.body, core.slotValues())))
                                        copied = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
