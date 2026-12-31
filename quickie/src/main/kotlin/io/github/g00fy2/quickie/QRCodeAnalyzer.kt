package io.github.g00fy2.quickie

import android.os.SystemClock
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

internal class QRCodeAnalyzer(
  private val barcodeFormats: IntArray,
  private val onSuccess: ((Barcode) -> Unit),
  private val onFailure: ((Exception) -> Unit),
  private val onPassCompleted: ((Boolean) -> Unit)
) : ImageAnalysis.Analyzer, DefaultLifecycleObserver {

  private var barcodeScanner: BarcodeScanner? = null
  private var frame = 0

  @Volatile
  private var closed = false

  @Volatile
  private var retryAfter = 0L

  @Synchronized
  override fun onDestroy(owner: LifecycleOwner) {
    closed = true
    barcodeScanner?.close()
    barcodeScanner = null
  }

  @Synchronized
  @ExperimentalGetImage
  override fun analyze(imageProxy: ImageProxy) {
    if (closed || SystemClock.elapsedRealtime() < retryAfter) return imageProxy.close()

    val task = try {
      val image = imageProxy.image ?: return imageProxy.close()
      val scanner = barcodeScanner ?: BarcodeScanning.getClient(barcodeFormats.toBarcodeScannerOptions()).also {
        barcodeScanner = it
      }
      val rotation = imageProxy.imageInfo.rotationDegrees
      val scan = scanner.process(InputImage.fromMediaImage(image, rotation))
      frame = (frame + 1) % 3
      if (frame != 0) scan else scan.onSuccessTask(Dispatchers.Default.asExecutor()) { codes ->
        if (closed || codes.isNotEmpty()) return@onSuccessTask Tasks.forResult(codes)
        val pixels = BarcodeImage.from(imageProxy)
        if (!pixels.hasContrast) return@onSuccessTask Tasks.forResult(codes)
        val bitmap = pixels.thicken().thicken().toBitmap()
        try {
          scanner.process(InputImage.fromBitmap(bitmap, rotation)).addOnCompleteListener { bitmap.recycle() }
        } catch (e: Exception) {
          bitmap.recycle()
          throw e
        }
      }
    } catch (e: Exception) {
      Tasks.forException<List<Barcode>>(e)
    }

    task.addOnCompleteListener { result ->
      imageProxy.use {
        if (closed) return@use

        val exception = result.exception
        if (exception != null) {
          retryAfter = SystemClock.elapsedRealtime() + 1000L
          onFailure(exception)
        } else if (result.isSuccessful) {
          result.result.firstOrNull()?.let(onSuccess)
        }
        onPassCompleted(exception != null)
      }
    }
  }
}

internal fun IntArray.toBarcodeScannerOptions(): BarcodeScannerOptions {
  val builder = BarcodeScannerOptions.Builder()
  if (isEmpty() || Barcode.FORMAT_ALL_FORMATS in this) {
    builder.setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
  } else {
    builder.setBarcodeFormats(first(), *copyOfRange(1, size))
  }
  return builder.build()
}