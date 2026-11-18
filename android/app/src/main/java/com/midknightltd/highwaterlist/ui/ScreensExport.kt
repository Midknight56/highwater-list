package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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

@Composable
fun ScreensExport(
    core: Core,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val priv by core.privateData.collectAsState()
    val confirmedItems = core.confirmedItems

    var pdf by remember { mutableStateOf(true) }
    var csv by remember { mutableStateOf(true) }
    var letterPdf by remember { mutableStateOf(false) }
    var includePhotos by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf("letter") }
    var isDone by remember { mutableStateOf(false) }

    ScreenFrame(
        title = "Export",
        onBack = onBack,
        backLabel = "Back",
    ) {
        if (confirmedItems.isEmpty()) {
            EmptyStateView(
                picture = { VectorScenes.Room(Modifier.padding(16.dp)) },
                line = "Add an item first.",
                button = "Back",
                onAction = onBack,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ExportOption(
                    title = "Contents list (PDF)",
                    checked = pdf,
                    onCheckedChange = { pdf = it },
                )

                ExportOption(
                    title = "Contents list (CSV)",
                    checked = csv,
                    onCheckedChange = { csv = it },
                )

                ExportOption(
                    title = "Letter (PDF)",
                    checked = letterPdf,
                    onCheckedChange = { letterPdf = it },
                )

                ExportOption(
                    title = "Include photos in the PDF",
                    checked = includePhotos,
                    onCheckedChange = { includePhotos = it },
                )

                ChoiceRow(
                    label = "Paper",
                    options = listOf("a4" to "A4", "letter" to "Letter"),
                    selected = paper,
                    onSelect = { paper = it },
                )

                if (letterPdf && priv.letter == null) {
                    ErrorLine(text = "Write the letter first.")
                }

                if (isDone) {
                    CardBox {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "✓",
                                    style = AppType.title,
                                    color = AppTheme.pal.success,
                                )
                                Text(
                                    text = "File ready",
                                    style = AppType.title,
                                    color = AppTheme.pal.success,
                                )
                            }
                            SandbagButton(
                                text = "Share export",
                                primary = false,
                                onClick = { /* Share sheet trigger */ },
                            )
                            Text(
                                text = "This file leaves the device when you share it.",
                                style = AppType.small,
                                color = AppTheme.pal.secondText,
                            )
                        }
                    }
                } else {
                    SandbagButton(
                        text = "Make the files",
                        primary = true,
                        onClick = { isDone = true },
                        enabled = (pdf || csv || letterPdf) && (!letterPdf || priv.letter != null),
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ExportOption(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = Tokens.inner),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = AppTheme.pal.main,
                checkmarkColor = AppTheme.pal.mainText,
            ),
        )
        Text(
            text = title,
            style = AppType.body,
            color = AppTheme.pal.text,
        )
    }
}
