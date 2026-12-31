package io.github.g00fy2.quickie

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.Result
import zxingcpp.BarcodeReader
import zxingcpp.BarcodeReader.Format
import io.github.g00fy2.quickie.config.BarcodeFormat as ScannerFormat

internal class BarcodeDecoder(barcodeFormats: IntArray) {
  private val formats = barcodeFormats.selectedFormats()
  private val reader = BarcodeReader(
    BarcodeReader.Options(
      formats = formats.mapTo(mutableSetOf()) { Format.valueOf(it.name) },
      tryHarder = true,
      tryRotate = true,
      tryInvert = true,
      tryDownscale = true,
      tryDenoise = true,
      maxNumberOfSymbols = 1,
      textMode = BarcodeReader.TextMode.PLAIN
    )
  )

  fun read(image: ImageProxy): Result? {
    val plane = image.planes.first()
    if (plane.pixelStride != 1 || !plane.buffer.isDirect) {
      return BarcodeImage.from(image).toBitmap().useBitmap { read(it) }
    }
    return reader.read(image).firstOrNull()?.toResult()
  }

  fun read(bitmap: Bitmap): Result? = reader.read(bitmap).firstOrNull()?.toResult()

  fun restore(image: BarcodeImage): Result? {
    if (BarcodeFormat.EAN_13 !in formats && BarcodeFormat.CODE_128 !in formats) return null
    val center = image.height / 2
    val offset = maxOf(16, image.height / 20)
    if (center <= offset + 2) return null

    fun readRow(y: Int) = restoreStripe(image.pixels, image.width, y)?.useBitmap { read(it) }
    val first = readRow(center) ?: return null
    if (first.barcodeFormat != BarcodeFormat.EAN_13 && first.barcodeFormat != BarcodeFormat.CODE_128) return null
    // Only accept a reconstructed code when two separate rows agree.
    for (row in intArrayOf(center - offset, center + offset)) {
      val other = readRow(row) ?: continue
      if (first.barcodeFormat == other.barcodeFormat && first.text == other.text) return first
    }
    return null
  }

  private fun BarcodeReader.Result.toResult(): Result? {
    if (error != null) return null
    var value = text ?: return null
    val type = when (format) {
      Format.QR_CODE_MODEL_1, Format.QR_CODE_MODEL_2 -> BarcodeFormat.QR_CODE
      Format.AZTEC_CODE -> BarcodeFormat.AZTEC
      Format.CODE_39_STD, Format.CODE_39_EXT -> BarcodeFormat.CODE_39
      Format.ITF_14 -> BarcodeFormat.ITF
      Format.COMPACT_PDF_417 -> BarcodeFormat.PDF_417
      Format.EAN_13, Format.ISBN, Format.UPC_A -> {
        if (value.length == 12 || value.length == 13 && value.startsWith('0')) {
          if (BarcodeFormat.UPC_A in formats) {
            value = value.takeLast(12)
            BarcodeFormat.UPC_A
          } else {
            value = value.padStart(13, '0')
            BarcodeFormat.EAN_13
          }
        } else {
          BarcodeFormat.EAN_13
        }
      }
      Format.UPC_E -> {
        value = extra["UPCE"] as? String ?: value
        BarcodeFormat.UPC_E
      }
      Format.CODABAR -> {
        if (value.length > 2 && value.first() in 'A'..'D' && value.last() in 'A'..'D') {
          value = value.substring(1, value.lastIndex)
        }
        BarcodeFormat.CODABAR
      }
      else -> formats.firstOrNull { it.name == format.name } ?: return null
    }
    if (type !in formats) return null

    return Result(value, bytes, null, type)
  }
}

internal fun IntArray.selectedFormats(): Set<BarcodeFormat> {
  val selected = if (isEmpty() || ScannerFormat.ALL_FORMATS.ordinal in this) {
    ScannerFormat.entries
  } else {
    map { ScannerFormat.entries[it] }
  }
  return selected.mapNotNullTo(mutableSetOf()) { it.value }
}