package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.addMissingOriginal
import com.midknightltd.highwaterlist.data.deletePhoto
import com.midknightltd.highwaterlist.data.saveItem
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Tests read the share intent here instead of starting the system chooser. */
val LocalShareHook = staticCompositionLocalOf<((Intent) -> Unit)?> { null }
/** Tests: stands in for the system file picker on S19 "Open a saved copy" (the size and a way to open the file). */
val LocalCopyPick = staticCompositionLocalOf<(() -> Pair<Long, () -> java.io.InputStream>?)?> { null }

/**
 * Makes the content link for a shared file. The app uses its FileProvider; a Windows unit test hands in its own,
 * because FileProvider matches folders with "/" and Windows paths use "\". The emulator proof covers the real one.
 */
val LocalShareUri = staticCompositionLocalOf<((android.content.Context, File) -> android.net.Uri)?> { null }

/** Tests hand in the file bytes for "Add it here" instead of the system picker. */
val LocalOriginalSource = staticCompositionLocalOf<(() -> ByteArray?)?> { null }

/** Web dateText: day, short month and year in the phone's own order. */
fun photoDate(iso: String): String = runCatching {
    LocalDate.parse(iso.take(10)).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
}.getOrDefault(iso.take(10))

/**
 * S24 Photo: one photo as evidence. The original at full size, when it was added, what links to it, and the controls.
 * The same parts and states as web S24 (web/src/screens/S24Photo.tsx).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ScreensPhotoView(
    core: Core,
    photoId: String,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val meta = ws.photos[photoId]
    val links = ws.items.values.filter { photoId in it.photoIds }
    val room = meta?.let { ws.rooms[it.roomId] }
    var ask by remember { mutableStateOf(false) }
    var wrongFile by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var reload by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val shareHook = LocalShareHook.current
    val originalSource = LocalOriginalSource.current
    val shareUri = LocalShareUri.current
    val img = rememberStoredImage(core, meta?.originalFile, meta?.file, key = reload)

    fun takeOriginal(bytes: ByteArray?) {
        if (meta == null || bytes == null) return
        if (core.addMissingOriginal(meta, bytes)) { wrongFile = false; reload++ } else wrongFile = true
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u -> takeOriginal(runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull()) }
    }

    fun unlink(itemId: String) {
        val it = ws.items[itemId] ?: return
        core.saveItem(it.copy(photoIds = it.photoIds - photoId, updatedAt = core.now()))
    }

    fun exportOriginal() {
        val m = meta ?: return
        val bytes = core.env.store.getFile(m.originalFile) ?: return
        val out = File(File(context.cacheDir, "export"), m.originalFile.substringAfterLast('/'))
        out.parentFile?.mkdirs()
        out.writeBytes(bytes)
        val uri = shareUri?.invoke(context, out) ?: FileProvider.getUriForFile(context, "${context.packageName}.camera", out)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = m.originalMime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (shareHook != null) shareHook(send)
        else context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    ScreenFrame(title = S("viewer.title"), onBack = onBack, backLabel = S("common.back")) {
        Column(modifier = Modifier.fillMaxWidth().testTag("photo-screen"), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            if (meta == null) {
                Text(text = S("viewer.elsewhere"), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("photo-elsewhere"))
                return@Column
            }
            val transform = rememberTransformableState { change, _, _ -> zoom = (zoom * change).coerceIn(1f, 4f) }
            if (img != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 420.dp)
                        .clip(RoundedCornerShape(Tokens.corner))
                        .background(AppTheme.pal.surface)
                        .semantics { contentDescription = S("viewer.zoom_label") }
                        .transformable(transform)
                        .testTag("photo-image"),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = img,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = zoom; scaleY = zoom },
                    )
                }
            } else {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        Text(text = S("viewer.elsewhere"), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("photo-elsewhere"))
                        SandbagButton(
                            text = S("viewer.add_here"),
                            primary = true,
                            modifier = Modifier.testTag("photo-add-here"),
                            onClick = { if (originalSource != null) takeOriginal(originalSource()) else picker.launch(arrayOf("image/*")) },
                        )
                        if (wrongFile) ErrorLine(text = S("viewer.wrong_file"))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                QuietButton(text = "-", modifier = Modifier.testTag("photo-zoom-out"), onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) })
                QuietButton(text = "+", modifier = Modifier.testTag("photo-zoom-in"), onClick = { zoom = (zoom + 0.5f).coerceAtMost(4f) })
            }
            Text(
                text = S("viewer.added", "date" to photoDate(meta.takenAt)),
                style = AppType.small,
                color = AppTheme.pal.secondText,
                modifier = Modifier.testTag("photo-added"),
            )
            SectionTitle(S("viewer.linked"))
            room?.let { Text(text = it.name, style = AppType.small, color = AppTheme.pal.text) }
            links.forEach { l ->
                // A FlowRow: at the largest text the Unlink button goes under the name instead of breaking it.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = l.name, style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.padding(end = Tokens.gap))
                    QuietButton(text = S("viewer.unlink"), modifier = Modifier.testTag("photo-unlink-${l.id}"), onClick = { unlink(l.id) })
                }
            }
            if (links.isEmpty()) Text(text = S("viewer.no_items"), style = AppType.small, color = AppTheme.pal.secondText)
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                SandbagButton(text = S("viewer.export"), primary = false, modifier = Modifier.widthIn(min = 140.dp).weight(1f).testTag("photo-export"), onClick = { exportOriginal() })
                SandbagButton(text = S("viewer.delete"), kind = SandbagKind.Danger, modifier = Modifier.widthIn(min = 140.dp).weight(1f).testTag("photo-delete"), onClick = { ask = true })
            }
            if (ask) {
                CardBox(modifier = Modifier.testTag("photo-delete-ask")) {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        Text(text = S("viewer.delete_ask", "n" to links.size), style = AppType.body, color = AppTheme.pal.text)
                        links.forEach { Text(text = it.name, style = AppType.small, color = AppTheme.pal.secondText) }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                            SandbagButton(
                                text = S("common.delete"),
                                kind = SandbagKind.Danger,
                                modifier = Modifier.weight(1f).testTag("photo-delete-yes"),
                                onClick = { core.deletePhoto(photoId); ask = false; onBack() },
                            )
                            SandbagButton(text = S("common.cancel"), primary = false, modifier = Modifier.weight(1f), onClick = { ask = false })
                        }
                    }
                }
            }
        }
    }
}
