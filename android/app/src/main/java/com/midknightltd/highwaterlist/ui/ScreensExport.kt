package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.savePaper
import com.midknightltd.highwaterlist.logic.ExportOptions
import com.midknightltd.highwaterlist.logic.MadeFile
import com.midknightltd.highwaterlist.logic.makeFiles
import com.midknightltd.highwaterlist.logic.paperFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * S17 Export, as web S17Export.tsx: the contents list PDF and CSV, the letter PDF, photos (with the PDF only), the
 * paper size saved in prefs. Files are made in the app cache under export/ and each one is shared on its own.
 */
@Composable
fun ScreensExport(
    core: Core,
    onBack: () -> Unit,
    onOpenPage: () -> Unit = {},
    onOpenLetter: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val priv by core.privateData.collectAsState()
    val ws by core.workspace.collectAsState()
    val shareHook = LocalShareHook.current
    val shareUri = LocalShareUri.current

    var pdf by remember { mutableStateOf(true) }
    var csv by remember { mutableStateOf(true) }
    var letter by remember { mutableStateOf(false) }
    var photos by remember { mutableStateOf(false) }
    val paper = priv.prefs?.paper ?: paperFor()
    var state by remember { mutableStateOf("idle") } // idle, running, failed, done: web's four states
    var made by remember { mutableStateOf<List<MadeFile>>(emptyList()) }
    // The letter was ticked but none is written, so it was not made (judge walk H7, as web a99a0d4).
    var letterMissing by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    val empty = ws.items.values.none { it.confirmed }
    val policyMissing = letter && priv.page?.policyNumber.isNullOrBlank()

    fun share(m: MadeFile) {
        val uri = shareUri?.invoke(context, m.file) ?: FileProvider.getUriForFile(context, "${context.packageName}.camera", m.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = m.mimeType.substringBefore(';')
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (shareHook != null) shareHook(send) else context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun run() {
        state = "running"
        letterMissing = false
        val o = ExportOptions(pdf = pdf, csv = csv, letter = letter, photos = photos && pdf, paper = paper)
        job = scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { makeFiles(context, core, o, isCancelled = { !isActive }) }
                made = res
                letterMissing = o.letter && core.letter == null
                // Never a silent end: no file made is not "File ready".
                state = if (!isActive) "idle" else if (res.isNotEmpty()) "done" else if (letterMissing) "idle" else "failed"
            } catch (e: kotlinx.coroutines.CancellationException) {
                state = "idle"
                throw e
            } catch (_: Throwable) {
                // As web: one failed export_end, then Retry.
                core.telemetry.log("export_end", mapOf("format" to if (o.pdf) "pdf" else if (o.csv) "csv" else "letter", "rows" to 0, "ok" to "0"))
                state = "failed"
            }
        }
    }

    ScreenFrame(
        title = S("export.title"),
        onBack = onBack,
        backLabel = S("common.back"),
        // The next step, Make files, is pinned at the bottom (the tab bar steps aside).
        bottom = if (!empty && state != "running") ({
            SandbagButton(
                text = S("export.make"),
                primary = true,
                modifier = Modifier.testTag("export-make"),
                enabled = pdf || csv || letter,
                onClick = { run() },
            )
        }) else null,
    ) {
        if (empty) {
            Text(text = S("send.add_first"), style = AppType.body, color = AppTheme.pal.text)
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // The four choices are one grouped list with hairlines.
                // 6 above and below each choice: the tap areas of two choices sit 12 apart, the hairline in the gap.
                ListCard {
                    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 6.dp)) { ExportOption(title = S("export.pdf"), checked = pdf, onCheckedChange = { pdf = it }) }
                    HairLine()
                    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 6.dp)) { ExportOption(title = S("export.csv"), checked = csv, onCheckedChange = { csv = it }) }
                    HairLine()
                    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 6.dp)) { ExportOption(title = S("export.letter"), checked = letter, onCheckedChange = { letter = it }) }
                    HairLine()
                    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 6.dp)) { ExportOption(title = S("export.photos"), checked = photos && pdf, enabled = pdf, onCheckedChange = { photos = it }) }
                }

                ChoiceRow(
                    label = S("export.paper"),
                    options = listOf("a4" to S("export.paper_a4"), "letter" to S("export.paper_letter")),
                    selection = paper,
                    onSelect = { core.savePaper(it) },
                )

                if (policyMissing) {
                    Text(
                        text = S("send.policy_number"),
                        style = AppType.body,
                        color = AppTheme.pal.error,
                        modifier = Modifier.heightIn(min = Tokens.touch).clickable { onOpenPage() }.padding(vertical = 12.dp),
                    )
                }

                Text(text = S("export.leaves"), style = AppType.small, color = AppTheme.pal.secondText)

                when (state) {
                    "running" -> {
                        ReadingMark(word = S("export.running"))
                        SandbagButton(
                            text = S("common.cancel"),
                            primary = false,
                            modifier = Modifier.testTag("export-cancel"),
                            onClick = { job?.cancel(); state = "idle" },
                        )
                    }
                    else -> Unit
                }

                if (letterMissing && state != "running") {
                    Text(
                        text = S("export.letter_first"),
                        style = AppType.body,
                        color = AppTheme.pal.error,
                        modifier = Modifier.heightIn(min = Tokens.touch).clickable { onOpenLetter() }.padding(vertical = 12.dp).testTag("export-letter-first"),
                    )
                }

                if (state == "failed") {
                    CardBox {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ErrorLine(text = S("export.failed"))
                            SandbagButton(text = S("common.retry"), primary = false, modifier = Modifier.testTag("export-retry"), onClick = { run() })
                        }
                    }
                }

                if (state == "done") {
                    CardBox(modifier = Modifier.testTag("export-done")) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = S("export.ready"), style = AppType.title, color = AppTheme.pal.successText)
                            }
                            for (m in made) {
                                SandbagButton(
                                    text = "${S("export.open")}: ${m.name}",
                                    primary = false,
                                    modifier = Modifier.testTag("export-file-${m.name}"),
                                    onClick = { share(m) },
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
internal fun ExportOption(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            // toggleable, not clickable: TalkBack says "tick box, ticked" (the box below only draws it).
            .toggleable(value = checked, enabled = enabled, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = Tokens.inner),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = AppTheme.pal.main,
                checkmarkColor = AppTheme.pal.mainText,
            ),
        )
        Text(
            text = title,
            style = AppType.body,
            color = if (enabled) AppTheme.pal.text else AppTheme.pal.secondText,
        )
    }
}

@androidx.compose.runtime.Composable
private fun HairLine() {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
}
