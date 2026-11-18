package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import kotlinx.coroutines.launch

/**
 * R27, as web Conflicts.tsx: "This item changed on another device." Both versions are kept until the person picks one.
 * It has no close: a conflict waits for a pick, and back does nothing here (the row keeps waiting either way).
 */
@Composable
fun ConflictSheetHost(core: Core) {
    val conflicts by core.conflicts.collectAsState()
    val ws by core.workspace.collectAsState()
    val key = conflicts.firstOrNull() ?: return
    val id = key.substringAfter('/')
    val name = when (key.substringBefore('/')) {
        "item" -> ws.items[id]?.name
        "room" -> ws.rooms[id]?.name
        "rule_card", "card" -> ws.ruleCards[id]?.title
        else -> null
    } ?: ""
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler { }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            // Swallows taps so nothing behind the sheet can be pressed; it is not a control itself.
            .pointerInput(Unit) { detectTapGestures { } }
            .safeDrawingPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppTheme.pal.background)
                .padding(Tokens.edge)
                .testTag("conflict-sheet"),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            SectionTitle(S("conflict.line"))
            if (name.isNotBlank()) Text(text = name, style = AppType.bodyBold, color = AppTheme.pal.text, modifier = Modifier.testTag("conflict-name"))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                SandbagButton(text = S("conflict.mine"), primary = true, modifier = Modifier.weight(1f).testTag("conflict-mine"),
                    onClick = { scope.launch { core.keepMine(key); core.syncNow() } })
                SandbagButton(text = S("conflict.theirs"), primary = false, modifier = Modifier.weight(1f).testTag("conflict-theirs"),
                    onClick = { scope.launch { core.takeCloud(key) } })
            }
        }
    }
}
