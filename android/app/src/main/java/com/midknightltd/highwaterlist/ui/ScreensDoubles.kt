package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.keepBoth
import com.midknightltd.highwaterlist.data.merge
import com.midknightltd.highwaterlist.data.pairs

/**
 * S8 Check doubles: settle two rows that look like the same thing.
 */
@Composable
fun DoublesScreen(
    core: Core,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val pairs = core.pairs

    ScreenFrame(
        // S8, as web S08Doubles.tsx: the title counts the pairs left; one pair per card.
        title = S("doubles.pairs", "n" to pairs.size),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = S("common.back")
    ) {
        if (pairs.isEmpty()) {
            EmptyStateView(
                line = S("doubles.empty"),
                button = S("common.done"),
                action = { nav.back() }
            )
        } else {
            val (a, b) = pairs.first()
            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = a.name, style = Type.bodyBold, color = Tokens.p.text)
                    Text(text = "x${a.qty}", style = Type.small, color = Tokens.p.secondText)
                }
            }

            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = b.name, style = Type.bodyBold, color = Tokens.p.text)
                    Text(text = "x${b.qty}", style = Type.small, color = Tokens.p.secondText)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Tokens.gap),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = S("doubles.same"),
                    modifier = Modifier.weight(1f),
                    onClick = { core.merge(a, b) }
                )
                SandbagButton(
                    text = S("doubles.two"),
                    modifier = Modifier.weight(1f),
                    kind = SandbagKind.Second,
                    onClick = { core.keepBoth(a, b) }
                )
            }
        }
    }
}
