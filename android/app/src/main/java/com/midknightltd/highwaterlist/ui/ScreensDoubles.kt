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
        title = S("doubles_title"),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = "Done"
    ) {
        if (pairs.isEmpty()) {
            EmptyStateView(
                line = "No doubles left",
                button = "Done",
                action = { nav.back() }
            )
        } else {
            val (a, b) = pairs.first()
            Text(
                text = "${counted(pairs.size, "pair")} to check",
                style = Type.bodyBold,
                color = Tokens.p.text
            )

            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = a.name, style = Type.bodyBold, color = Tokens.p.text)
                    Text(text = "Qty: ${a.qty}  •  ${a.damageState ?: "damaged"}", style = Type.small, color = Tokens.p.secondText)
                }
            }

            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = b.name, style = Type.bodyBold, color = Tokens.p.text)
                    Text(text = "Qty: ${b.qty}  •  ${b.damageState ?: "damaged"}", style = Type.small, color = Tokens.p.secondText)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Tokens.gap),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = "Same item",
                    modifier = Modifier.weight(1f),
                    onClick = { core.merge(a, b) }
                )
                SandbagButton(
                    text = "Two items",
                    modifier = Modifier.weight(1f),
                    kind = SandbagKind.Second,
                    onClick = { core.keepBoth(a, b) }
                )
            }
        }
    }
}
