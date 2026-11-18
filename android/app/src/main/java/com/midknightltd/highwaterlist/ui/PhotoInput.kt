package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

/** One photo from the camera or the picker: the bitmap the model reads and the JPEG bytes the app keeps. */
class PickedPhoto(val bitmap: Bitmap, val jpeg: ByteArray)

/** Tests provide their own photo here; the app leaves it null and uses the camera and the system picker. */
val LocalPhotoSource = staticCompositionLocalOf<(() -> PickedPhoto?)?> { null }

/** The longest side the app keeps. A phone photo is scaled down to this before it is saved or read. */
private const val MAX_SIDE = 1600

fun toPicked(src: Bitmap): PickedPhoto {
    val scale = MAX_SIDE.toFloat() / maxOf(src.width, src.height)
    val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return PickedPhoto(bmp, out.toByteArray())
}

class PhotoActions(val take: () -> Unit, val pick: () -> Unit)

@Composable
fun rememberPhotoActions(onResult: (PickedPhoto?) -> Unit): PhotoActions {
    val override = LocalPhotoSource.current
    val context = LocalContext.current
    val shot = remember { File(File(context.cacheDir, "camera"), "shot.jpg") }
    val shotUri: Uri by lazy { shot.parentFile?.mkdirs(); FileProvider.getUriForFile(context, context.packageName + ".camera", shot) }
    fun decode(uri: Uri): PickedPhoto? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.let { toPicked(it) }
    }.getOrNull()
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        onResult(if (ok) decode(shotUri) else null)
        shot.delete()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        onResult(uri?.let { decode(it) })
    }
    if (override != null) return PhotoActions(take = { onResult(override()) }, pick = { onResult(override()) })
    return PhotoActions(
        take = { camera.launch(shotUri) },
        pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}
