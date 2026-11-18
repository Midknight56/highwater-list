package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.deleteAllData
import com.midknightltd.highwaterlist.data.loadWalkthrough
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.highwaterlist.data.setSync

@Composable
fun ScreensMore(
    core: Core,
    onOpenGate: () -> Unit,
    onOpenLedger: () -> Unit,
    onOpenWhatGoesUp: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenClaimDetails: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val privateData by core.privateData.collectAsState()
    val consent = privateData.consent

    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "More",
            style = AppType.title,
            color = AppTheme.pal.text,
        )

        MoreLink(
            title = S("more.model"),
            subtitle = if (core.gate.isReady) S("more.model_ready") else S("more.model_not_ready"),
            onClick = onOpenGate,
        )

        CardBox {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PalSwitch(
                    title = S("more.cloud"),
                    line = if (consent?.cloudHelpOn == true) core.closedReason()?.let { S("up.blocked", "why" to reasonWords(it)) } ?: S("common.yes") else S("more.cloud_line_off"),
                    on = consent?.cloudHelpOn ?: false,
                    onToggle = {
                        val next = !(consent?.cloudHelpOn ?: false)
                        val c = core.consent
                        if (next && (c.adult == "unknown" || c.currentCountry == null)) onOpenWhatGoesUp(true) else core.setCloudHelp(next)
                    },
                )
                Text(
                    text = S("more.models", "list" to core.config.models("cloud_models_light").joinToString(", ")),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                Text(
                    text = S("more.cloud_off"),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = S("up.title"),
                    primary = false,
                    onClick = { onOpenWhatGoesUp(false) },
                )
            }
        }

        CardBox {
            PalSwitch(
                title = "Sync my list",
                line = "Off keeps rows on this device. Nothing is written to your account.",
                on = consent?.syncOn ?: false,
                onToggle = {
                    val next = !(consent?.syncOn ?: false)
                    core.setSync(next)
                },
            )
        }

        MoreLink(
            title = "Ledger",
            subtitle = "Which side answered",
            onClick = onOpenLedger,
        )

        MoreLink(
            title = "Claim details",
            subtitle = ws.claim?.lossDate?.let { Format.date(it) } ?: "Loss date and home",
            onClick = onOpenClaimDetails,
        )

        MoreLink(
            title = "Account",
            subtitle = if (consent?.syncOn == true) "All synced" else "Saved here",
            onClick = {},
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SandbagButton(
                text = "Walkthrough claim",
                primary = false,
                onClick = { core.loadWalkthrough() },
                enabled = ws.claim == null,
            )
            if (ws.claim != null) {
                Text(
                    text = "The walkthrough loads only into an empty list.",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
            }
        }

        SandbagButton(
            text = "Delete my data",
            primary = false,
            onClick = { confirmDelete = true },
        )

        MoreLink(
            title = "About",
            subtitle = "Version 0.1.0",
            onClick = onOpenAbout,
        )

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete my data?", style = AppType.title) },
            text = {
                Text(
                    "This removes your list, photos, personal page and settings from this device. It cannot be undone.",
                    style = AppType.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        core.deleteAllData()
                        confirmDelete = false
                    },
                ) {
                    Text("Delete everything", color = AppTheme.pal.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = AppTheme.pal.text)
                }
            },
        )
    }
}

@Composable
private fun MoreLink(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    CardBox(
        modifier = Modifier.clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = subtitle,
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
            }
            Text(
                text = ">",
                style = AppType.title,
                color = AppTheme.pal.secondText,
            )
        }
    }
}
