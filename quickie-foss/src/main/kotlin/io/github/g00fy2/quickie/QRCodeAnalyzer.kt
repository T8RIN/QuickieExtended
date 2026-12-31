package io.github.g00fy2.quickie

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.Result
import io.github.g00fy2.quickie.config.BarcodeFormat

internal class QRCodeAnalyzer(
  barcodeFormats: IntArray = intArrayOf(BarcodeFormat.QR_CODE.ordinal),
  private val onSuccess: (Result) -> Unit,
  private val onFailure: (Throwable) -> Unit,
  private val onPassCompleted: (Boolean) -> Unit
) : ImageAnalysis.Analyzer {

  private val reader by lazy { BarcodeDecoder(barcodeFormats) }
  private var passIndex = 0
  private var retryAfter = 0L

  override fun analyze(imageProxy: ImageProxy) {
    try {
      if (SystemClock.elapsedRealtime() < retryAfter) return
      val result = reader.read(imageProxy) ?: retry(imageProxy)
      if (result != null) {
        passIndex = 0
        onSuccess(result)
        onPassCompleted(false)
      }
    } catch (error: Exception) {
      retryAfter = SystemClock.elapsedRealtime() + 1000
      onFailure(error)
    } finally {
      imageProxy.close()
    }
  }

  // Keep scanning live frames while spreading the more expensive retries over successive misses.
  private fun retry(image: ImageProxy): Result? {
    val pass = BarcodePass.entries[passIndex]
    passIndex = (passIndex + 1) % BarcodePass.entries.size
    if (maxOf(image.width, image.height) > 700 &&
      pass in BarcodePass.ENLARGE..BarcodePass.CONTRAST
    ) return null
    return BarcodeImage.from(image).scan(pass, reader::restore) { reader.read(it) }
  }
}