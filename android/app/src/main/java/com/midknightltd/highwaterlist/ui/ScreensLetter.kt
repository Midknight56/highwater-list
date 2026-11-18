package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.builtinLetterBody
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.data.slotValues
import com.midknightltd.highwaterlist.logic.fillSlots

private val ASK_OPTIONS = listOf(
    "advance" to "Advance payment",
    "adjuster_visit" to "Adjuster visit",
    "more_time" to "More time",
    "policy_copy" to "Copy of policy",
    "inspection_copy" to "Copy of inspection report",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensLetter(
    core: Core,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val priv by core.privateData.collectAsState()
    val savedLetter = priv.letter
    val selectedAsks = remember {
        mutableStateListOf<String>().apply {
            if (savedLetter != null) {
                addAll(savedLetter.asks)
            } else {
                add("advance")
            }
        }
    }

    var bodyText by remember {
        val raw = savedLetter?.body ?: core.builtinLetterBody(selectedAsks)
        mutableStateOf(fillSlots(raw, core.slotValues()))
    }

    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    ScreenFrame(
        title = "Letter",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionTitle("Asks to include")

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
                verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            ) {
                ASK_OPTIONS.forEach { (key, label) ->
                    val isSelected = selectedAsks.contains(key)
                    val bg = if (isSelected) AppTheme.pal.main else AppTheme.pal.surface
                    val fg = if (isSelected) AppTheme.pal.mainText else AppTheme.pal.text
                    val border = if (isSelected) Color.Transparent else AppTheme.pal.line

                    Box(
                        modifier = Modifier
                            .heightIn(min = Tokens.touch)
                            .widthIn(min = Tokens.touch)
                            .clip(CircleShape)
                            .background(bg)
                            .border(1.dp, border, CircleShape)
                            .clickable {
                                if (isSelected) {
                                    selectedAsks.remove(key)
                                } else {
                                    selectedAsks.add(key)
                                }
                                val raw = core.builtinLetterBody(selectedAsks)
                                bodyText = fillSlots(raw, core.slotValues())
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isSelected) {
                                Text(
                                    text = "✓",
                                    style = AppType.small,
                                    color = fg,
                                )
                            }
                            Text(
                                text = label,
                                style = AppType.small,
                                color = fg,
                            )
                        }
                    }
                }
            }

            SectionTitle("Draft")

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AppTheme.pal.surface)
                    .border(1.dp, AppTheme.pal.line, RoundedCornerShape(8.dp))
                    .padding(8.dp),
            ) {
                TextField(
                    value = bodyText,
                    onValueChange = { bodyText = it },
                    textStyle = AppType.body,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SandbagButton(
                    text = if (copied) "Copied" else "Copy text",
                    primary = false,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        clipboard.setText(AnnotatedString(bodyText))
                        copied = true
                    },
                )

                SandbagButton(
                    text = "Save draft",
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        core.saveLetter(
                            body = bodyText,
                            asks = selectedAsks.toList(),
                            origin = "builtin",
                            edited = true,
                        )
                        onBack()
                    },
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
