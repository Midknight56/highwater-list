package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.accountKind
import com.midknightltd.highwaterlist.data.askAgain
import com.midknightltd.highwaterlist.data.LinkView
import com.midknightltd.highwaterlist.data.keepThisList
import com.midknightltd.highwaterlist.data.startLink
import com.midknightltd.highwaterlist.data.useAccountList
import com.midknightltd.highwaterlist.data.copyArchive
import com.midknightltd.highwaterlist.data.OlderList
import com.midknightltd.highwaterlist.data.RestoreOut
import com.midknightltd.highwaterlist.data.olderLists
import com.midknightltd.highwaterlist.data.openOlderList
import com.midknightltd.highwaterlist.data.restoreCopy
import com.midknightltd.highwaterlist.data.copyName
import com.midknightltd.highwaterlist.data.deleteMyData
import com.midknightltd.highwaterlist.data.proofDueOn
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.loadWalkthrough
import com.midknightltd.highwaterlist.data.pendingChanges
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.highwaterlist.data.setSync
import com.midknightltd.highwaterlist.data.signOutAccount
import com.midknightltd.highwaterlist.data.updateClaim
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.isRealDate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Gets a Google ID token for Link Google. Tests give their own; the app uses Credential Manager. */
val LocalGoogleToken = androidx.compose.runtime.staticCompositionLocalOf<(suspend (android.content.Context) -> com.midknightltd.hybridkit.base.GoogleToken)?> { null }

/** Credential Manager with the project's web client id, which the google-services plugin reads from the config file. */
private suspend fun realGoogleToken(ctx: android.content.Context): com.midknightltd.hybridkit.base.GoogleToken {
    val id = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
    if (id == 0) return com.midknightltd.hybridkit.base.GoogleToken.Failed("NO_WEB_CLIENT")
    var c = ctx
    while (c !is android.app.Activity && c is android.content.ContextWrapper) c = c.baseContext
    // Token, Cancelled (the did not finish line) or Failed (the did not work line); the kit logs the reason.
    return com.midknightltd.hybridkit.base.GoogleSignIn.idToken(c, ctx.getString(id))
}

/** S19 More: model, cloud help, sync, ledger, claim details, account, save a copy, walkthrough, delete, about. As web S19. */
@Composable
fun ScreensMore(
    core: Core,
    onOpenGate: () -> Unit,
    onOpenLedger: () -> Unit,
    onOpenWhatGoesUp: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenExport: () -> Unit = {},
    onOpenList: () -> Unit = {},
) {
    val ws by core.workspace.collectAsState()
    val privateData by core.privateData.collectAsState()
    val account by core.env.account.state.collectAsState()
    val consent = privateData.consent
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shareHook = LocalShareHook.current
    val shareUri = LocalShareUri.current
    val tokenHook = LocalGoogleToken.current

    // Saved with the screen, so a restart keeps the open card (the account card while the Google picker is up).
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var syncAsk by remember { mutableStateOf(false) }
    fun toggle(name: String) { open = if (open == name) null else name }

    // S19 "Open a saved copy" (16.A8): the size is read first, then the file as a stream, off the main thread.
    val copyPick = LocalCopyPick.current
    var restoreMsg by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf<RestoreOut.Ready?>(null) }
    var picked by remember { mutableStateOf<OlderList?>(null) }
    var olderTick by remember { mutableStateOf(0) }
    fun took(size: Long, input: () -> java.io.InputStream) {
        scope.launch {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { core.restoreCopy(size, input) }
            when (r) {
                is RestoreOut.Ready -> { ready = r; restoreMsg = null }
                RestoreOut.TooBig -> restoreMsg = S("restore.too_big")
                RestoreOut.Bad -> restoreMsg = S("restore.bad")
            }
            olderTick++
        }
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val size = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
                ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
            took(size) { context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("no stream") }
        }
    }
    fun openList(name: String) {
        if (core.openOlderList(name)) { ready = null; picked = null; open = null; olderTick++; onOpenList() }
    }

    PageScroll(Modifier.fillMaxWidth().testTag("more-screen")) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = S("tab.more"), style = AppType.title, color = AppTheme.pal.text)

            MoreLink(
                title = S("more.model"),
                subtitle = if (core.gate.isReady) S("more.model_ready") else S("more.model_not_ready"),
                onClick = onOpenGate,
            )

            CardBox {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PalSwitch(
                        title = S("more.cloud"),
                        line = if (consent?.cloudHelpOn == true) core.closedReason()?.let { S("up.blocked", "why" to reasonWords(it)) } else S("more.cloud_line_off"),
                        on = consent?.cloudHelpOn ?: false,
                        // As web: the switch only turns cloud help on or off; the questions wait behind the Continue below.
                        onToggle = { core.setCloudHelp(!(consent?.cloudHelpOn ?: false)) },
                    )
                    val why = if (consent?.cloudHelpOn == true) core.closedReason() else null
                    if (why == "questions" || why == "age") {
                        SandbagButton(text = S("up.continue"), primary = true, modifier = Modifier.testTag("more-cloud-continue"), onClick = { onOpenWhatGoesUp(true) })
                    }
                    Text(text = S("more.models", "list" to core.config.models("cloud_models_light").joinToString(", ")), style = AppType.small, color = AppTheme.pal.secondText)
                    Text(text = S("more.cloud_off"), style = AppType.small, color = AppTheme.pal.secondText)
                    if (consent?.textFeatures?.isNotEmpty() == true) {
                        SandbagButton(text = S("more.ask_again"), primary = false, modifier = Modifier.testTag("more-ask-again"), onClick = { core.askAgain() })
                    }
                    SandbagButton(text = S("up.title"), primary = false, onClick = { onOpenWhatGoesUp(false) })
                }
            }

            CardBox {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PalSwitch(
                        title = S("more.sync"),
                        line = S("more.sync_line"),
                        on = consent?.syncOn ?: false,
                        modifier = Modifier.testTag("more-sync"),
                        onToggle = { if (consent?.syncOn == true) core.setSync(false) else syncAsk = true },
                    )
                    if (syncAsk) {
                        Text(text = S("more.sync_on_title"), style = AppType.bodyBold, color = AppTheme.pal.text)
                        Text(text = S("more.sync_on_line"), style = AppType.small, color = AppTheme.pal.secondText)
                        ButtonPair {
                            SandbagButton(text = S("more.enable_sync"), primary = true, modifier = Modifier.testTag("more-sync-yes"), onClick = { syncAsk = false; core.setSync(true) })
                            SandbagButton(text = S("more.keep_local"), primary = false, onClick = { syncAsk = false })
                        }
                    }
                }
            }

            MoreLink(title = S("more.ledger"), subtitle = S("more.ledger_line"), onClick = onOpenLedger)

            if (ws.claim != null) {
                MoreLink(title = S("more.claim"), subtitle = "", tag = "more-claim", onClick = { toggle("claim") })
                if (open == "claim") ClaimCard(core) { open = null }
            }

            MoreLink(
                title = S("more.account"),
                subtitle = if (consent?.syncOn == true) S("chip.synced") else S("chip.saved_here"),
                tag = "more-account",
                onClick = { toggle("account") },
            )
            if (open == "account") {
                var outAsk by remember { mutableStateOf(false) }
                val link by core.link.collectAsState()
                val linkBusy by core.linkBusy.collectAsState()
                val kind = remember(account) { core.accountKind() }
                CardBox(modifier = Modifier.testTag("more-account-card")) {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        Text(
                            text = when (kind) { "google" -> S("more.google"); "anonymous" -> S("more.anonymous"); else -> S("more.not_signed") },
                            style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-account-kind"),
                        )
                        if (kind != "google") {
                            SandbagButton(
                                text = S("more.link_google"), primary = true, enabled = !linkBusy && core.online,
                                modifier = Modifier.fillMaxWidth().testTag("more-link-google"),
                                onClick = { core.startLink { (tokenHook ?: ::realGoogleToken)(context) } },
                            )
                        }
                        when (val l = link) {
                            is LinkView.Clash -> Column(modifier = Modifier.testTag("more-collision"), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                                Text(text = S("more.collision"), style = AppType.body, color = AppTheme.pal.text)
                                // R29: both counts and last saved dates, then each choice with what it does to this device's
                                // list (20 Nov: a tap swapped the list on his Pixel without that being clear).
                                Text(text = S("more.this_device"), style = AppType.bodyBold, color = AppTheme.pal.text)
                                Text(text = sideText(ws.items.size, ws.claim?.updatedAt), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-side-device"))
                                Text(text = S("more.your_account"), style = AppType.bodyBold, color = AppTheme.pal.text)
                                Text(text = sideText(l.theirs, l.theirSaved), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-side-account"))
                                SandbagButton(text = S("more.use_account"), primary = false, modifier = Modifier.fillMaxWidth().testTag("more-use-account"), onClick = {
                                    scope.launch { core.link.value = if (core.useAccountList(l.handle)) null else LinkView.Failed }
                                })
                                Text(text = S("more.use_account_note"), style = AppType.small, color = AppTheme.pal.secondText)
                                SandbagButton(text = S("more.keep_this"), primary = true, modifier = Modifier.fillMaxWidth().testTag("more-keep-this"), onClick = {
                                    core.keepThisList(); core.link.value = null
                                })
                                Text(text = S("more.keep_this_note"), style = AppType.small, color = AppTheme.pal.secondText)
                            }
                            LinkView.Cancelled -> Text(text = S("more.link_cancelled"), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-link-cancelled"))
                            LinkView.Failed -> Text(text = S("more.link_failed"), style = AppType.body, color = AppTheme.pal.error, modifier = Modifier.testTag("more-link-failed"))
                            else -> {}
                        }
                        if (kind != "none") {
                            if (!outAsk) {
                                SandbagButton(text = S("more.sign_out"), kind = SandbagKind.Danger, modifier = Modifier.testTag("more-sign-out"), onClick = { outAsk = true })
                            } else {
                                val pending = core.pendingChanges()
                                if (pending > 0) Text(text = S("more.sign_out_warn", "n" to pending), style = AppType.small, color = AppTheme.pal.secondText)
                                ButtonPair {
                                    SandbagButton(text = S("more.sign_out"), kind = SandbagKind.Danger, modifier = Modifier.testTag("more-sign-out-yes"), onClick = { scope.launch { core.signOutAccount(); outAsk = false } })
                                    SandbagButton(text = S("common.cancel"), primary = false, onClick = { outAsk = false })
                                }
                            }
                        }
                    }
                }
            }

            MoreLink(title = S("more.copy"), subtitle = S("more.copy_line"), tag = "more-copy", onClick = { toggle("copy") })
            if (open == "copy") {
                CardBox {
                    SandbagButton(text = S("export.make"), primary = true, modifier = Modifier.fillMaxWidth().testTag("more-copy-make"), onClick = {
                        val out = File(File(context.cacheDir, "export"), core.copyName())
                        out.parentFile?.mkdirs()
                        out.writeBytes(core.copyArchive())
                        val uri = shareUri?.invoke(context, out) ?: FileProvider.getUriForFile(context, "${context.packageName}.camera", out)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        if (shareHook != null) shareHook(send) else context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        open = null
                    })
                }
            }

            MoreLink(title = S("more.restore"), subtitle = "", tag = "more-restore", onClick = { toggle("restore"); ready = null; restoreMsg = null })
            if (open == "restore") {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        restoreMsg?.let { Text(text = it, style = AppType.body, color = AppTheme.pal.error, modifier = Modifier.testTag("more-restore-error")) }
                        val r = ready
                        if (r != null) {
                            Text(text = S("restore.ready", "date" to Format.date(r.madeOn), "n" to r.items), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-restore-ready"))
                            Text(text = S("restore.kept"), style = AppType.small, color = AppTheme.pal.secondText)
                            ButtonPair {
                                SandbagButton(text = S("restore.open"), primary = true, modifier = Modifier.testTag("more-restore-open"), onClick = { openList(r.name) })
                                SandbagButton(text = S("restore.keep"), primary = false, modifier = Modifier.testTag("more-restore-keep"), onClick = { ready = null; open = null })
                            }
                        } else {
                            SandbagButton(text = S("more.restore"), primary = true, modifier = Modifier.fillMaxWidth().testTag("more-restore-pick"), onClick = {
                                val hook = copyPick
                                if (hook != null) hook()?.let { (size, input) -> took(size, input) } else picker.launch(arrayOf("application/json", "*/*"))
                            })
                        }
                    }
                }
            }

            MoreLink(title = S("more.older"), subtitle = "", tag = "more-older", onClick = { toggle("older"); picked = null })
            if (open == "older") {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        val rows = remember(olderTick, ws) { core.olderLists() }
                        val p = picked
                        if (p != null) {
                            Text(text = S("more.older_row", "date" to Format.date(p.date), "n" to p.items), style = AppType.body, color = AppTheme.pal.text)
                            Text(text = S("restore.kept"), style = AppType.small, color = AppTheme.pal.secondText)
                            ButtonPair {
                                SandbagButton(text = S("restore.open"), primary = true, modifier = Modifier.testTag("more-older-open"), onClick = { openList(p.name) })
                                SandbagButton(text = S("common.cancel"), primary = false, onClick = { picked = null })
                            }
                        } else {
                            if (rows.isEmpty()) Text(text = S("more.copy_none"), style = AppType.small, color = AppTheme.pal.secondText)
                            rows.forEach { row ->
                                SandbagButton(text = S("more.older_row", "date" to Format.date(row.date), "n" to row.items), primary = false,
                                    modifier = Modifier.fillMaxWidth().testTag("more-older-${row.name}"), onClick = { picked = row })
                            }
                        }
                    }
                }
            }

            MoreLink(title = S("more.walkthrough"), subtitle = "", tag = "more-walkthrough", onClick = { toggle("walkthrough") })
            if (open == "walkthrough") {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        Text(text = if (ws.items.isNotEmpty()) S("more.walkthrough_full") else S("more.walkthrough_line"), style = AppType.body, color = AppTheme.pal.text)
                        SandbagButton(
                            text = S("common.start"), primary = true, enabled = ws.items.isEmpty(),
                            modifier = Modifier.fillMaxWidth().testTag("more-walkthrough-start"),
                            onClick = { if (core.loadWalkthrough()) { open = null; onOpenList() } },
                        )
                    }
                }
            }

            MoreLink(title = S("more.delete"), subtitle = "", tag = "more-delete", onClick = { toggle("delete") })
            if (open == "delete") DeleteCard(core, onOpenExport) { open = null }

            // The policy page the web build makes from PRIVACY.md, opened in the browser (shared/tables/app.json privacy_url).
            val uri = LocalUriHandler.current
            MoreLink(
                title = S("more.privacy"),
                subtitle = "",
                tag = "more-privacy",
                onClick = { uri.openUri(Shared.json("tables/app.json")["privacy_url"]?.jsonPrimitive?.content.orEmpty()) },
            )

            MoreLink(
                title = S("more.about"),
                subtitle = S("about.version", "v" to Shared.json("tables/app.json")["version"]?.jsonPrimitive?.content.orEmpty()),
                onClick = onOpenAbout,
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/** Web S19 ClaimSheet: the loss date, what happened and the home; a date that moves a due date asks first. */
@Composable
private fun ClaimCard(core: Core, onDone: () -> Unit) {
    val c = core.claim ?: return
    var date by remember { mutableStateOf(c.lossDate) }
    var cause by remember { mutableStateOf(c.cause) }
    var home by remember { mutableStateOf(c.homeKind) }
    var confirmed by remember { mutableStateOf(false) }
    val err = if (!isRealDate(date) || date > core.today()) S("setup.date_error") else null
    // As web: only a change of the proof of loss due date asks first.
    val before = core.proofDueOn(c.lossDate)
    val after = if (err == null && date != c.lossDate) core.proofDueOn(date) else null
    val moved = if (before != null && after != null && before != after) Format.date(before) to Format.date(after) else null
    fun keys(group: String) = Shared.json("tables/labels.json")[group]?.jsonObject?.keys?.toList().orEmpty()
    CardBox(modifier = Modifier.testTag("more-claim-card")) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            HintField(label = S("setup.date"), value = date, onValueChange = { date = it.trim(); confirmed = false }, placeholder = core.today(), error = err, modifier = Modifier.testTag("more-claim-date"))
            ChoiceRow(label = S("setup.cause"), options = keys("cause").map { it to S.label("cause", it) }, selected = cause, onSelect = { cause = it })
            ChoiceRow(label = S("setup.home"), options = keys("home_kind").map { it to S.label("home_kind", it) }, selected = home, onSelect = { home = it })
            if (moved != null && !confirmed) {
                Text(text = S("more.loss_change", "a" to moved.first, "b" to moved.second), style = AppType.body, color = AppTheme.pal.text)
                SandbagButton(text = S("more.confirm"), primary = true, modifier = Modifier.fillMaxWidth().testTag("more-claim-confirm"), onClick = { confirmed = true })
            } else {
                SandbagButton(text = S("common.save"), primary = true, enabled = err == null, modifier = Modifier.fillMaxWidth().testTag("more-claim-save"), onClick = {
                    if (core.updateClaim(date, cause, home)) onDone()
                })
            }
        }
    }
}

/** Web S19 DeleteSheet: what goes, then the typed phrase. Export first opens S17. */
@Composable
private fun DeleteCard(core: Core, onOpenExport: () -> Unit, onDone: () -> Unit) {
    val ws by core.workspace.collectAsState()
    var step by remember { mutableStateOf(1) }
    var typed by remember { mutableStateOf("") }
    // Web DeleteSheet: null, "working", or "failed" (the delete stopped; the sign in and this copy stay, Try again).
    var phase by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val cloud = core.consent.syncOn && core.env.account.state.value is com.midknightltd.hybridkit.base.SignInState.SignedIn
    fun go(withCloud: Boolean) {
        phase = "working"
        scope.launch { if (core.deleteMyData(withCloud)) { phase = null; onDone() } else phase = "failed" }
    }
    CardBox(modifier = Modifier.testTag("more-delete-card")) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            Text(text = S("delete.step1"), style = AppType.bodyBold, color = AppTheme.pal.text)
            if (phase == "failed") {
                Text(text = S("delete.failed"), style = AppType.body, color = AppTheme.pal.error, modifier = Modifier.testTag("more-delete-failed"))
                ButtonPair {
                    SandbagButton(text = S("common.retry"), kind = SandbagKind.Danger, modifier = Modifier.testTag("more-delete-retry"), onClick = { go(cloud) })
                    SandbagButton(text = S("common.cancel"), primary = false, onClick = onDone)
                }
            } else if (phase == "working") {
                Text(text = S("delete.working") + "...", style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-delete-working"))
            } else if (step == 1) {
                Text(text = S("delete.scope_local", "items" to ws.items.size, "photos" to ws.photos.size), style = AppType.body, color = AppTheme.pal.text)
                if (core.consent.syncOn) Text(text = S("delete.scope_cloud"), style = AppType.body, color = AppTheme.pal.text)
                val archives = remember { core.env.store.archiveCount() }
                if (archives > 0) Text(text = S("delete.scope_archives", "n" to archives), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("more-delete-archives"))
                ButtonPair {
                    SandbagButton(text = S("delete.export_first"), primary = false, onClick = onOpenExport)
                    SandbagButton(text = S("common.next"), kind = SandbagKind.Danger, modifier = Modifier.testTag("more-delete-next"), onClick = { step = 2 })
                }
            } else {
                HintField(label = S("delete.type"), value = typed, onValueChange = { typed = it }, placeholder = "", modifier = Modifier.testTag("more-delete-type"))
                val noSignal = cloud && !core.online
                if (noSignal) Text(text = S("delete.needs_signal"), style = AppType.body, color = AppTheme.pal.error, modifier = Modifier.testTag("more-delete-needs-signal"))
                ButtonPair {
                    SandbagButton(
                        text = if (noSignal) S("delete.local_only") else S("delete.go"), kind = SandbagKind.Danger, enabled = typed.trim() == S("delete.phrase"),
                        modifier = Modifier.testTag("more-delete-go"),
                        onClick = { go(cloud && !noSignal) },
                    )
                    SandbagButton(text = S("common.cancel"), primary = false, onClick = onDone)
                }
            }
        }
    }
}

@Composable
private fun MoreLink(title: String, subtitle: String, onClick: () -> Unit, tag: String? = null) {
    CardBox(modifier = Modifier.clickable { onClick() }.then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.touch),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // 18 sp, as the list rows: a long word in a 28 sp title does not fit 320 dp at the largest text.
                Text(text = title, style = AppType.title.copy(fontSize = 18.sp, lineHeight = 24.sp), color = AppTheme.pal.text)
                if (subtitle.isNotEmpty()) Text(text = subtitle, style = AppType.small, color = AppTheme.pal.secondText)
            }
            AppIcon("chevron_right", tint = AppTheme.pal.secondText)
        }
    }
}

/** One side of the R29 choice: its item count and, when known, the day it was last saved. */
private fun sideText(n: Int, saved: String?): String =
    if (saved != null) S("more.collision_row", "n" to n, "date" to com.midknightltd.highwaterlist.data.Format.date(saved)) else S("more.collision_row_new", "n" to n)
