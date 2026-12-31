package io.github.g00fy2.quickie

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.g00fy2.quickie.extensions.QrProcessor
import kotlin.math.roundToInt

private const val MAX_FILTER_SIZE = 1600

internal inline fun <T> Bitmap.useBitmap(block: (Bitmap) -> T): T = try {
  block(this)
} finally {
  recycle()
}

internal suspend fun <T> Bitmap.scanBarcode(
  restore: ((BarcodeImage) -> T?)? = null,
  strengthenStrokes: Boolean = false,
  decode: suspend (Bitmap) -> T?
): T? {
  if (config != Bitmap.Config.ARGB_8888) {
    return copy(Bitmap.Config.ARGB_8888, false).useBitmap { it.scanBarcode(restore, strengthenStrokes, decode) }
  }
  decode(this)?.let { return it }

  val size = maxOf(width, height)
  if (size <= MAX_FILTER_SIZE) return scanFiltered(restore, strengthenStrokes, decode)
  val scale = MAX_FILTER_SIZE.toFloat() / size
  return scale(
    (width * scale).roundToInt().coerceAtLeast(1),
    (height * scale).roundToInt().coerceAtLeast(1)
  ).useBitmap { decode(it) ?: it.scanFiltered(restore, strengthenStrokes, decode) }
}

private suspend fun <T> Bitmap.scanFiltered(
  restore: ((BarcodeImage) -> T?)?,
  strengthenStrokes: Boolean,
  decode: suspend (Bitmap) -> T?
): T? {
  val image = BarcodeImage.from(this)
  if (image.hasContrast) {
    if (strengthenStrokes) {
      image.thicken().thicken().toBitmap().useBitmap { decode(it) }?.let { return it }
    }
    for (pass in BarcodePass.entries) {
      image.scan(pass, restore) { decode(it) }?.let { return it }
    }
  }
  if (!QrProcessor.isConfigured() && width >= 32 && height >= 32) return null
  return createBitmap(width + 32, height + 32).applyCanvas {
    drawColor(Color.WHITE)
    drawBitmap(this@scanFiltered, 16f, 16f, null)
  }.useBitmap { decode(QrProcessor.process(it)) }
}