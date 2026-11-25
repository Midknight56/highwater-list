package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import com.midknightltd.highwaterlist.logic.Shared
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun ScreensAbout(
    onBack: () -> Unit,
) {
    // S23, as web S23About.tsx: the words from shared/tables/strings.en.json, the maker and version from
    // shared/tables/app.json, the offer check sources from shared/rules/offer-sources.json.
    val app = Shared.json("tables/app.json")
    val sources = Shared.json("rules/offer-sources.json")["sources"]?.jsonArray.orEmpty()
        .map { it.jsonObject["title"]?.jsonPrimitive?.content.orEmpty() to it.jsonObject["url"]?.jsonPrimitive?.content.orEmpty() }
    val uri = LocalUriHandler.current
    ScreenFrame(
        title = S("about.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AboutNote(title = S("about.not_title"), body = S("about.not"))
            AboutNote(title = S("about.data_title"), body = S("about.data"))
            AboutNote(title = S("about.appcheck_title"), body = S("about.appcheck"))
            AboutNote(title = S("about.licence"), body = app["maker"]?.jsonPrimitive?.content.orEmpty())
            CardBox {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = S("about.sources"), style = AppType.title, color = AppTheme.pal.text)
                    for ((title, url) in sources) {
                        Text(
                            text = title,
                            style = AppType.body,
                            color = AppTheme.pal.accentText,
                            modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { uri.openUri(url) }.padding(vertical = 12.dp),
                        )
                    }
                }
            }
            Text(
                text = S("about.version", "v" to app["version"]?.jsonPrimitive?.content.orEmpty()),
                style = AppType.small,
                color = AppTheme.pal.secondText,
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
