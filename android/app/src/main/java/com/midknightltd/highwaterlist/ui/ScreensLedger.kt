package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core

private val FEATURES = listOf(
    "F1 Photo",
    "F2 Line",
    "F3 Note",
    "F4 Booklet",
    "F5 Page",
    "F6 Letter",
    "F7 Room",
    "F8 Price",
)

@Composable
fun ScreensLedger(
    core: Core,
    onBack: () -> Unit,
) {
    ScreenFrame(
        title = "Ledger",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FEATURES.forEach { feat ->
                CardBox {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = feat,
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            CountCell(count = 0, label = "On this device")
                            CountCell(count = 0, label = "In the cloud")
                            CountCell(count = 0, label = "Waiting")
                            CountCell(count = 0, label = "Rejected")
                        }
                    }
                }
            }

            Text(
                text = "An answer with no reported source counts in none of the columns.",
                style = AppType.small,
                color = AppTheme.pal.secondText,
            )

            SectionTitle("Jobs")

            Text(
                text = "No jobs.",
                style = AppType.body,
                color = AppTheme.pal.secondText,
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CountCell(
    count: Int,
    label: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = count.toString(),
            style = AppType.money,
            color = AppTheme.pal.text,
        )
        Text(
            text = label,
            style = AppType.small,
            color = AppTheme.pal.secondText,
        )
    }
}
