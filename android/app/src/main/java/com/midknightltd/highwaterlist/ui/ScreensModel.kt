package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core

@Composable
fun ScreensModel(
    core: Core,
    onBack: () -> Unit,
) {
    var resultText by remember { mutableStateOf<String?>(null) }
    var resultSide by remember { mutableStateOf("device") }
    var resultMs by remember { mutableStateOf(145L) }

    ScreenFrame(
        title = "On device model",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CardBox {
                Column(
                    modifier = Modifier.fillMaxWidth(),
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
                            text = "Model is ready to use",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                    }
                    Text(
                        text = "Model: Android AICore / Gemini Nano",
                        style = AppType.small,
                        color = AppTheme.pal.secondText,
                    )
                }
            }

            SandbagButton(
                text = "Check again",
                primary = false,
                onClick = {},
            )

            SectionTitle("Try it")

            SandbagButton(
                text = "Try it",
                primary = true,
                onClick = {
                    resultSide = "device"
                    resultMs = 120L
                    resultText = "Refrigerator, stove, microwave."
                },
            )

            SandbagButton(
                text = "Try cloud",
                primary = false,
                onClick = {
                    resultSide = "cloud"
                    resultMs = 450L
                    resultText = "Refrigerator, coffee maker, toaster."
                },
            )

            if (resultText != null) {
                CardBox(raised = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SourceChip(side = resultSide)
                            Text(
                                text = "$resultMs ms",
                                style = AppType.money,
                                color = AppTheme.pal.secondText,
                            )
                        }
                        Text(
                            text = resultText ?: "",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
