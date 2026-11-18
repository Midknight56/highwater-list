package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/** The crop box as parts of the photo, each from 0 to 1. The start box leaves a tenth off each side, as web. */
data class CropBox(val x: Float = 0.1f, val y: Float = 0.1f, val w: Float = 0.8f, val h: Float = 0.8f)

/**
 * The exact image the cloud gets for "Review photo" (spec S5, 16.A8): only the box, drawn into a new bitmap so no
 * metadata goes with it, the long edge at most [maxEdge], as JPEG. Returns the bitmap and its bytes.
 */
fun cropForCloud(src: Bitmap, b: CropBox, maxEdge: Int = 1024): Pair<Bitmap, ByteArray> {
    val x = (b.x * src.width).toInt().coerceIn(0, src.width - 1)
    val y = (b.y * src.height).toInt().coerceIn(0, src.height - 1)
    val w = (b.w * src.width).toInt().coerceIn(1, src.width - x)
    val h = (b.h * src.height).toInt().coerceIn(1, src.height - y)
    var out = Bitmap.createBitmap(src, x, y, w, h)
    val scale = maxEdge.toFloat() / maxOf(w, h)
    if (scale < 1f) out = Bitmap.createScaledBitmap(out, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
    val bytes = ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    return out to bytes
}

/** A crop of this photo went to the cloud with the person's Send (photos.shared_crop). */
fun Core.markSharedCrop(photoId: String) {
    val p = workspace.value.photos[photoId] ?: return
    if (p.sharedCrop) return
    save({ it.copy(photos = it.photos + (photoId to p.copy(sharedCrop = true))) }, "photo/$photoId")
}
