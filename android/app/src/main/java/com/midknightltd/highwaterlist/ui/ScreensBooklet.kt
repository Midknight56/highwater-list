package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core

data class BookletPageItem(
    val number: Int,
    var selected: Boolean,
    val hasText: Boolean,
)

@Composable
fun ScreensBooklet(
    core: Core,
    onBack: () -> Unit,
) {
    var hasBooklet by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }

    val pages = remember {
        mutableStateListOf<BookletPageItem>().apply {
            // Sample pages
            for (i in 1..24) {
                add(BookletPageItem(number = i, selected = i != 1 && i != 24, hasText = i != 24))
            }
        }
    }

    ScreenFrame(
        title = "Policy booklet",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (sent) {
                CardBox {
                    Text(
                        text = "Saved. It will be read when the cloud has room, or when signal returns.",
                        style = AppType.body,
                        color = AppTheme.pal.text,
                    )
                }
                SandbagButton(
                    text = "Done",
                    primary = true,
                    onClick = onBack,
                )
            } else if (!hasBooklet) {
                Text(
                    text = "Pick the wording booklet only. Up to 14 MB and 1,000 pages.",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )

                SandbagButton(
                    text = "Pick the PDF",
                    primary = true,
                    onClick = { hasBooklet = true },
                )

                SandbagButton(
                    text = "Use the sample booklet",
                    primary = false,
                    onClick = { hasBooklet = true },
                )
            } else {
                SectionTitle("Pages to send")

                val selectedCount = pages.count { it.selected }
                val leftOutCount = pages.count { !it.selected && it.hasText }
                val noTextCount = pages.count { !it.hasText }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChipView(text = "$selectedCount selected", kind = ChipKind.Device)
                    ChipView(text = "$leftOutCount left out", kind = ChipKind.Plain)
                    ChipView(text = "$noTextCount no text", kind = ChipKind.Waiting)
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pages.chunked(6).forEach { chunk ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            chunk.forEach { page ->
                                val bg = when {
                                    !page.hasText -> AppTheme.pal.raised
                                    page.selected -> AppTheme.pal.main
                                    else -> AppTheme.pal.surface
                                }
                                val fg = when {
                                    !page.hasText -> AppTheme.pal.secondText
                                    page.selected -> AppTheme.pal.mainText
                                    else -> AppTheme.pal.text
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bg)
                                        .border(1.dp, AppTheme.pal.line, RoundedCornerShape(8.dp))
                                        .clickable(enabled = page.hasText) {
                                            val idx = pages.indexOfFirst { it.number == page.number }
                                            if (idx != -1) {
                                                pages[idx] = pages[idx].copy(selected = !pages[idx].selected)
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${page.number}",
                                        style = AppType.small,
                                        color = fg,
                                    )
                                }
                            }
                            // Fill remaining space if chunk has fewer than 6 items
                            for (k in chunk.size until 6) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                SandbagButton(
                    text = "Send to reader",
                    primary = true,
                    onClick = { sent = true },
                    enabled = selectedCount > 0,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
