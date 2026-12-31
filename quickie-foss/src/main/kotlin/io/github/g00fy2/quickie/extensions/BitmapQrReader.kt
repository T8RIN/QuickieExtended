package io.github.g00fy2.quickie.extensions

import android.content.Intent
import android.graphics.Bitmap
import com.google.zxing.NotFoundException
import io.github.g00fy2.quickie.BarcodeDecoder
import io.github.g00fy2.quickie.content.QRContent
import io.github.g00fy2.quickie.scanBarcode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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

fun Bitmap.readQrCodeIntent(
  barcodeFormats: IntArray,
  onSuccess: (Intent) -> Unit,
  onFailure: (Throwable) -> Unit
) {
  CoroutineScope(Dispatchers.Default).launch {
    val result = runCatching {
      val reader = BarcodeDecoder(barcodeFormats)
      scanBarcode(reader::restore) { reader.read(it) }?.toIntent()
        ?: throw NotFoundException.getNotFoundInstance()
    }
    result.fold(onSuccess, onFailure)
  }
}