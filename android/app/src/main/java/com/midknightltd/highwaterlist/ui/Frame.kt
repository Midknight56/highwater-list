package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun TopBar(
    title: String = "Highwater List",
    online: Boolean = true,
    syncWords: String = "Saved here",
    onOpenLedger: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // At a large font (over 1.3) the two chips go on their own line under the name, so the name keeps its words.
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val chips: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SignalChip(online = online)
            SyncChip(text = syncWords, onClick = onOpenLedger)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Tokens.p.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge, vertical = 6.dp)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            if (onBack != null) {
                Box(
                    modifier = Modifier
                        .size(Tokens.touch)
                        .clip(CircleShape)
                        .testTag("btn:back")
                        .semantics { role = Role.Button }
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text("<", style = Type.title, color = Tokens.p.text)
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AppMark(size = 24.dp)
                    Waterline(color = Tokens.p.main, width = 24.dp)
                }
            }

            Text(
                text = title,
                style = Type.bodyBold,
                color = Tokens.p.text,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )

            if (!large) chips()
        }
        if (large) Row(Modifier.padding(start = Tokens.edge, end = Tokens.edge, bottom = 6.dp)) { chips() }
    }
}

@Composable
fun BottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Tokens.p.surface)
            .border(width = 1.dp, color = Tokens.p.line)
            .padding(horizontal = Tokens.edge)
            .heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MainTab.entries.forEach { tab ->
            val isSelected = current == tab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    }
                    .clickable { onSelect(tab) }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // The tabs share one row: at the largest font (2.0) a tab name no longer fits with 8 dp each
                    // side, so the tab name grows to 1.3 at most. Everything else on screen grows to the full size.
                    val d = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.3f)),
                    ) {
                        Text(
                            text = tab.title,
                            style = Type.smallBold,
                            color = if (isSelected) Tokens.p.main else Tokens.p.secondText
                        )
                    }
                    if (isSelected) {
                        Waterline(color = Tokens.p.main, width = 24.dp)
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenFrame(
    title: String,
    onBack: () -> Unit,
    backLabel: String = "Back",
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    ScreenFrame(
        title = title,
        modifier = modifier,
        onClose = onBack,
        closeLabel = backLabel,
        actionText = actionText,
        onAction = onAction,
        content = content,
    )
}

@Composable
fun ScreenFrame(
    title: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    closeLabel: String = "Close",
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
    ) {
        // Title Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge, vertical = Tokens.inner)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = Type.title,
                color = Tokens.p.text,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                if (actionText != null && onAction != null) {
                    QuietButton(text = actionText, onClick = onAction)
                }
                if (onClose != null) {
                    QuietButton(text = closeLabel, onClick = onClose)
                }
            }
        }

        // Scrollable content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.edge)
                .padding(top = Tokens.inner)
                .padding(bottom = Tokens.edge),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            content()
        }
    }
}
