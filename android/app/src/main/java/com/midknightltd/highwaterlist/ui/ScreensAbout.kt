package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ScreensAbout(
    onBack: () -> Unit,
) {
    ScreenFrame(
        title = "About",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AboutNote(
                title = "What it does not do",
                body = "It does not file the claim. It does not set what the insurer owes. Estimates are rough guides for you to check.",
            )

            AboutNote(
                title = "Where your data lives",
                body = "Your list and photos are saved on this Android device. Your personal policy page never leaves it. Photos leave only when you send one reviewed crop.",
            )

            AboutNote(
                title = "The cloud",
                body = "Cloud calls need App Check. Cloud help is off until you turn it on.",
            )

            AboutNote(
                title = "Rules and sources",
                body = "Every limit and date comes from your own policy. The offer check cites United Policyholders, Depreciation Basics (uphelp.org). It is general guidance, not law.",
            )

            AboutNote(
                title = "Version",
                body = "Highwater List 0.1.0",
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AboutNote(
    title: String,
    body: String,
) {
    CardBox {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = AppType.title,
                color = AppTheme.pal.text,
            )
            Text(
                text = body,
                style = AppType.body,
                color = AppTheme.pal.secondText,
            )
        }
    }
}
