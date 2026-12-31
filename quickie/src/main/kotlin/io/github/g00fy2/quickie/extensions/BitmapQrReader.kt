package io.github.g00fy2.quickie.extensions

import android.content.Intent
import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import io.github.g00fy2.quickie.content.QRContent
import io.github.g00fy2.quickie.scanBarcode
import io.github.g00fy2.quickie.toBarcodeScannerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun Bitmap.readQrCode(
  barcodeFormats: IntArray,
  onSuccess: (QRContent) -> Unit,
  onFailure: (Throwable) -> Unit
) {
  readQrCodeIntent(
    barcodeFormats = barcodeFormats,
    onSuccess = { onSuccess(it.toQuickieContentType()) },
    onFailure = onFailure
  )
}

internal fun Bitmap.readQrCodeIntent(
  barcodeFormats: IntArray,
  onSuccess: (Intent) -> Unit,
  onFailure: (Throwable) -> Unit
) {
  CoroutineScope(Dispatchers.Default).launch {
    val result = runCatching {
      BarcodeScanning.getClient(barcodeFormats.toBarcodeScannerOptions()).use { scanner ->
        val products = mutableSetOf<Pair<Int, String>>()
        var original = true
        scanBarcode(strengthenStrokes = true) { bitmap ->
          if (bitmap.width < 32 || bitmap.height < 32) return@scanBarcode null
          val codes = scanner.process(InputImage.fromBitmap(bitmap, 0)).await()
          if (original) {
            original = false
            return@scanBarcode codes.firstOrNull()
          }

          // A filter can create a false retail barcode from artwork. Confirm it on a second pass.
          codes.distinctBy { it.format to it.rawValue }.firstOrNull { code ->
            val value = code.rawValue
            code.valueType != Barcode.TYPE_PRODUCT || value != null && !products.add(code.format to value)
          }
        }?.toIntent() ?: throw NoSuchElementException("No barcode found")
      }
    }
    withContext(Dispatchers.Main.immediate) {
      result.fold(onSuccess, onFailure)
    }
  }
}