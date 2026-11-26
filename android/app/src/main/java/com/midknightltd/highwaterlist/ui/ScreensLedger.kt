package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.BOOKLET_JOB
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.logged
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.launch

/** The features web S22 shows, in its order. */
private val LEDGER_FEATURES = listOf(FeatureIds.F1, FeatureIds.F2, FeatureIds.F3, FeatureIds.F4, FeatureIds.F5, FeatureIds.F6,
    FeatureIds.F7, FeatureIds.F8)

/** The feature's name in words, the same words the What goes up box shows. */
internal fun ledgerName(feature: String): String = S("up.feature_$feature")

/** Every row's feature and name. */
internal fun ledgerRows(): List<Pair<String, String>> = LEDGER_FEATURES.map { it to ledgerName(it) }

private fun featureOfKind(kind: String) = if (kind == BOOKLET_JOB) FeatureIds.F4 else FeatureIds.F8

private fun stateKey(s: JobStatus) = when (s) {
    JobStatus.WAITING, JobStatus.WAITING_QUOTA -> "ledger.waiting"
    JobStatus.RUNNING -> "common.reading"
    JobStatus.DONE -> "common.done"
    JobStatus.FAILED -> "ledger.failed"
    JobStatus.BLOCKED -> "ledger.blocked"
    // Highwater queues no source version, so the kit never marks a job superseded here.
    JobStatus.SUPERSEDED -> "common.done"
}

/** S22 Ledger: per feature counts (device, cloud, waiting, rejected) from the run ledger, then the jobs. */
@Composable
fun ScreensLedger(
    core: Core,
    onBack: () -> Unit,
) {
    val qc by core.queue.counts.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val jobs by core.env.jobStore.observe().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val counts by produceState(emptyList<com.midknightltd.hybridkit.ledger.FeatureCounts>(), qc, jobs) {
        val waiting = jobs.filter { it.status == JobStatus.WAITING || it.status == JobStatus.WAITING_QUOTA || it.status == JobStatus.RUNNING }
            .groupingBy { featureOfKind(it.kind) }.eachCount()
        value = core.ledger.counts(LEDGER_FEATURES, waiting)
    }
    ScreenFrame(
        title = S("ledger.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            ledgerRows().forEach { (id, name) ->
                val c = counts.firstOrNull { it.feature == id }
                CardBox(modifier = Modifier.testTag("ledger-$id")) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = name, style = AppType.title, color = AppTheme.pal.text)
                        // Two rows of two equal cells, left aligned, as the web card: a label and its number, and the words
                        // wrap inside their cell at the largest font.
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                            CountCell(count = c?.onDevice ?: 0, label = S("ledger.device"), tag = "ledger-$id-device", modifier = Modifier.weight(1f))
                            CountCell(count = c?.inCloud ?: 0, label = S("ledger.cloud"), tag = "ledger-$id-cloud", modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                            CountCell(count = c?.waiting ?: 0, label = S("ledger.waiting"), tag = "ledger-$id-waiting", modifier = Modifier.weight(1f))
                            CountCell(count = c?.rejected ?: 0, label = S("ledger.rejected"), tag = "ledger-$id-rejected", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Text(text = S("ledger.unreported"), style = AppType.small, color = AppTheme.pal.secondText)

            SectionTitle(S("ledger.jobs"))
            val sorted = jobs.sortedByDescending { it.createdAt }
            if (sorted.isEmpty()) {
                Text(text = S("ledger.none"), style = AppType.body, color = AppTheme.pal.secondText)
            }
            sorted.forEach { j -> JobCard(core, j, online, onTryNow = { scope.launch { core.logged("job_action", mapOf("action" to "retry", "kind" to j.kind), { _: Unit -> "success" }) { core.queue.runNow(j.id); core.queue.runDue(online) } } }, onCancel = { scope.launch { core.logged("job_action", mapOf("action" to "cancel", "kind" to j.kind), { _: Unit -> "success" }) { core.queue.remove(j.id) } } }) }
        }
    }
}

@Composable
private fun JobCard(core: Core, j: CloudJob, online: Boolean, onTryNow: () -> Unit, onCancel: () -> Unit) {
    val here = j.deviceId == null || j.deviceId == core.env.deviceId
    val now = core.env.clock.nowMs()
    val early = j.nextTryAt > now
    val waiting = j.status == JobStatus.WAITING || j.status == JobStatus.WAITING_QUOTA
    CardBox(modifier = Modifier.testTag("job-${j.status.name.lowercase()}")) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.inner), verticalAlignment = Alignment.CenterVertically) {
                Text(text = ledgerName(featureOfKind(j.kind)), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.weight(1f))
                ChipView(text = S(stateKey(j.status)), kind = ChipKind.Plain)
            }
            if (j.nextTryAt > 0 && j.status != JobStatus.DONE && early) {
                Text(text = S("ledger.next_try", "time" to Format.clock(j.nextTryAt)), style = AppType.small, color = AppTheme.pal.secondText)
            }
            j.lastError?.let { e ->
                val words = when (e) {
                    "rate_limited" -> S("wait.cloud", "time" to Format.clock(if (j.nextTryAt > 0) j.nextTryAt else now))
                    "offline" -> S("wait.signal")
                    else -> S("err.cloud_refused")
                }
                Text(text = words, style = AppType.small, color = AppTheme.pal.error)
            }
            // R10: the app closed mid send; it may have reached the cloud.
            if (j.status == JobStatus.FAILED && j.uncertain) Text(text = S("job.uncertain"), style = AppType.small, color = AppTheme.pal.error, modifier = Modifier.testTag("job-uncertain"))
            if (!here && j.status != JobStatus.DONE) Text(text = S("ledger.on_phone"), style = AppType.small, color = AppTheme.pal.secondText)
            if (here) {
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                    // A blocked job (sign in again) has no wait time: Try now runs it again once access is back.
                    if (((waiting && !early) || j.status == JobStatus.BLOCKED) && online) SandbagButton(text = S("ledger.try_now"), primary = false, onClick = onTryNow)
                    if (waiting) SandbagButton(text = S("common.cancel"), primary = false, onClick = onCancel)
                    if (j.status == JobStatus.FAILED) SandbagButton(text = S("ledger.retry"), primary = false, onClick = onTryNow)
                }
            }
        }
    }
}

@Composable
private fun CountCell(count: Int, label: String, tag: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = AppType.small, color = AppTheme.pal.secondText)
        Text(text = count.toString(), style = AppType.money, color = AppTheme.pal.text, modifier = Modifier.testTag(tag))
    }
}
