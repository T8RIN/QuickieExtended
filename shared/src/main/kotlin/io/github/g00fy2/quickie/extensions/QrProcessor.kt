package io.github.g00fy2.quickie.extensions

import android.graphics.Bitmap

fun interface QrProcessor {
  fun process(bitmap: Bitmap): Bitmap

  companion object : QrProcessor {
    @Volatile
    private var processImpl: ((Bitmap) -> Bitmap)? = null

    fun setProcessor(processor: (Bitmap) -> Bitmap) {
      processImpl = processor
    }

    internal fun isConfigured() = processImpl != null

    override fun process(bitmap: Bitmap): Bitmap = processImpl?.invoke(bitmap) ?: bitmap
  }
}