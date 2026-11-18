package com.midknightltd.highwaterlist.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.SendOut
import com.midknightltd.highwaterlist.data.personalValues
import com.midknightltd.highwaterlist.data.sendBooklet
import com.midknightltd.highwaterlist.data.runJobsNow
import com.midknightltd.highwaterlist.logic.PageInfo
import com.midknightltd.highwaterlist.logic.ReadResult
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.bytesText
import com.midknightltd.highwaterlist.logic.readBooklet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Tests provide the PDF bytes here; the app leaves it null and uses the system file picker. */
val LocalPdfSource = staticCompositionLocalOf<(() -> ByteArray?)?> { null }

private enum class Pick { SELECTED, LEFT_OUT, NO_TEXT }

/**
 * S13 Booklet: pick the PDF, choose pages (personal pages start left out and stay out), build a text only send file,
 * the What goes up sheet, then a queued job (F4). The same steps as web S13.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensBooklet(
    core: Core,
    onBack: () -> Unit,
) {
    val priv by core.privateData.collectAsState()
    val counts by core.queue.counts.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val override = LocalPdfSource.current
    var step by remember { mutableStateOf("pick") }
    var err by remember { mutableStateOf<String?>(null) }
    var pages by remember { mutableStateOf<List<PageInfo>>(emptyList()) }
    val picks = remember { mutableStateMapOf<Int, Pick>() }
    var review by remember { mutableStateOf<PageInfo?>(null) }
    var sha by remember { mutableStateOf("") }

    fun got(bytes: ByteArray?) {
        if (bytes == null) return
        err = null
        step = "reading"
        scope.launch {
            val r = withContext(Dispatchers.Default) { readBooklet(bytes, core.personalValues()) }
            when {
                r is ReadResult.Bad -> { err = S("booklet.${r.reason}"); step = "pick" }
                r is ReadResult.Ok && r.scan -> { err = S("booklet.scan"); step = "pick" }
                r is ReadResult.Ok -> {
                    pages = r.pages
                    picks.clear()
                    r.pages.forEach { p -> picks[p.page] = if (!p.readable) Pick.NO_TEXT else if (p.personal) Pick.LEFT_OUT else Pick.SELECTED }
                    sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    step = "pages"
                }
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        got(uri?.let { u -> runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() })
    }
    fun count(k: Pick) = picks.values.count { it == k }
    val selected = pages.filter { picks[it.page] == Pick.SELECTED }

    fun build() {
        if (selected.isEmpty()) return
        step = "building"
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                core.sendBooklet(selected.map { SentPage(it.page, it.text) }, pages.size, count(Pick.LEFT_OUT), count(Pick.NO_TEXT), sha)
            }
            when (out) {
                SendOut.Queued -> {
                    step = "sent"
                    core.runJobsNow()
                }
                SendOut.Closed -> { err = S("booklet.cloud_off"); step = "pages" }
                SendOut.NotSent -> step = "pages"
            }
        }
    }

    ScreenFrame(
        title = S("booklet.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            if (step == "pick") {
                SandbagButton(
                    text = S("booklet.pick"),
                    primary = true,
                    modifier = Modifier.testTag("booklet-pick"),
                    onClick = { if (override != null) got(override()) else picker.launch(arrayOf("application/pdf")) },
                )
                // The walkthrough booklet ships in the app, so one press loads it with no file to fetch.
                SandbagButton(
                    text = S("booklet.use_walkthrough"),
                    primary = false,
                    modifier = Modifier.testTag("booklet-walkthrough"),
                    onClick = { got(runCatching { context.assets.open("shared/fixtures/walkthrough/policy-wording.pdf").use { it.readBytes() } }.getOrNull()) },
                )
            }
            err?.let { ErrorLine(text = it) }
            if (step == "reading" || step == "building") ReadingMark(word = S("common.reading"))

            if (step == "pages") {
                SectionTitle(S("booklet.pages"))
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    ChipView(text = "${S("booklet.selected")} ${count(Pick.SELECTED)}", kind = ChipKind.Device)
                    ChipView(text = "${S("booklet.left_out")} ${count(Pick.LEFT_OUT)}", kind = ChipKind.Plain)
                    ChipView(text = "${S("booklet.no_text")} ${count(Pick.NO_TEXT)}", kind = ChipKind.Waiting)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                    pages.forEach { p ->
                        val k = picks[p.page] ?: Pick.NO_TEXT
                        CardBox(modifier = Modifier.testTag("page-${p.page}")) {
                            Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(text = p.page.toString(), style = AppType.money, color = AppTheme.pal.text)
                                when {
                                    k == Pick.NO_TEXT -> Text(text = S("booklet.no_text"), style = AppType.small, color = AppTheme.pal.secondText)
                                    p.personal -> {
                                        Text(text = S("booklet.personal"), style = AppType.small, color = AppTheme.pal.error)
                                        SandbagButton(text = S("booklet.review_page"), primary = false, onClick = { review = p })
                                    }
                                    else -> SandbagButton(
                                        text = if (k == Pick.SELECTED) S("booklet.selected") else S("booklet.left_out"),
                                        primary = k == Pick.SELECTED,
                                        enabled = !(k == Pick.SELECTED && count(Pick.SELECTED) <= 1),
                                        onClick = { picks[p.page] = if (k == Pick.SELECTED) Pick.LEFT_OUT else Pick.SELECTED },
                                    )
                                }
                            }
                        }
                    }
                }
                if (count(Pick.SELECTED) == 0) ErrorLine(text = S("booklet.one_page"))
                Text(text = S("booklet.check_every"), style = AppType.small, color = AppTheme.pal.secondText)
                SandbagButton(text = S("booklet.build"), primary = true, enabled = count(Pick.SELECTED) > 0, modifier = Modifier.testTag("booklet-build"), onClick = { build() })
                Text(text = bytesText(selected.sumOf { it.text.length }.toLong()), style = AppType.small, color = AppTheme.pal.secondText)
            }

            if (step == "sent") {
                CardBox(modifier = Modifier.testTag("booklet-sent")) {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        // As web S13: with no signal it says the file waits for signal; else the Policy tab's booklet state.
                        if (!core.online) {
                            Text(text = S("booklet.saved_signal"), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("booklet-state"))
                        } else {
                            BookletStateLine(core)
                        }
                        SandbagButton(text = S("common.done"), primary = false, onClick = onBack)
                    }
                }
            }
        }
    }

    review?.let { p ->
        CardBox {
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                SectionTitle("${S("booklet.review_page")} ${p.page}")
                Text(text = p.text, style = AppType.small, color = AppTheme.pal.text)
                SandbagButton(text = S("booklet.left_out"), primary = true, onClick = { picks[p.page] = Pick.LEFT_OUT; review = null })
            }
        }
    }
}
