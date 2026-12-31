package io.github.g00fy2.quickie

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import androidx.camera.core.ImageProxy
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import kotlin.math.atan2
import kotlin.math.hypot

internal enum class BarcodePass {
  MEDIAN, DESKEW, THICKEN, ENLARGE, CONTRAST, LOCAL
}

internal class BarcodeImage private constructor(
  val width: Int,
  val height: Int,
  val pixels: IntArray
) {
  private val low by lazy(LazyThreadSafetyMode.NONE) { pixels.min() }
  private val high by lazy(LazyThreadSafetyMode.NONE) { pixels.max() }
  val hasContrast get() = high - low >= 8

  private val isDark by lazy(LazyThreadSafetyMode.NONE) { pixels.average() < 128 }
  private val filtered by lazy(LazyThreadSafetyMode.NONE) { median() }

  inline fun <T> scan(
    pass: BarcodePass,
    noinline restore: ((BarcodeImage) -> T?)?,
    decode: (Bitmap) -> T?
  ): T? {
    if (!hasContrast) return null
    val image = when (pass) {
      BarcodePass.MEDIAN -> filtered
      BarcodePass.DESKEW -> filtered.deskew() ?: return null
      BarcodePass.THICKEN -> thicken()
      BarcodePass.LOCAL -> filtered.threshold(inverted = isDark)
      else -> {
        if (maxOf(width, height) > 700) return null
        if (pass == BarcodePass.CONTRAST && high - low == 255) return null
        enlarge(normalize = pass == BarcodePass.CONTRAST).also {
          if (pass == BarcodePass.ENLARGE) it.toBitmap().useBitmap(decode)?.let { result -> return result }
          it.sharpen()
        }
      }
    }
    val result = image.toBitmap().useBitmap(decode)
    return if (result == null && pass == BarcodePass.DESKEW) restore?.invoke(image) else result
  }

  fun toBitmap(): Bitmap {
    val colors = IntArray(pixels.size) { Color.BLACK or (pixels[it] * 0x010101) }
    return Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
  }

  // Join thin, disconnected strokes in stylized QR codes.
  fun thicken(): BarcodeImage {
    val result = pixels.copyOf()
    val step = maxOf(1, minOf(width, height) / 320)
    val row = width * step
    for (y in step until height - step) {
      for (x in step until width - step) {
        val i = y * width + x
        result[i] = minOf(
          minOf(pixels[i - row - step], pixels[i - row], pixels[i - row + step]),
          minOf(pixels[i - step], pixels[i], pixels[i + step]),
          minOf(pixels[i + row - step], pixels[i + row], pixels[i + row + step])
        )
      }
    }
    return BarcodeImage(width, height, result)
  }

  private fun median(): BarcodeImage {
    val result = pixels.copyOf()
    for (y in 1 until height - 1) {
      var i = y * width
      var a = pixels[i - width]
      var b = pixels[i]
      var c = pixels[i + width]
      var low1 = minOf(a, b, c)
      var high1 = maxOf(a, b, c)
      var mid1 = a + b + c - low1 - high1
      var low2 = low1
      var high2 = high1
      var mid2 = mid1
      for (x in 1 until width) {
        i++
        a = pixels[i - width]
        b = pixels[i]
        c = pixels[i + width]
        val low3 = minOf(a, b, c)
        val high3 = maxOf(a, b, c)
        val mid3 = a + b + c - low3 - high3
        // The 3x3 median is the median of the largest low, middle median and smallest high.
        if (x > 1) {
          result[i - 1] = middle(
            maxOf(low1, low2, low3),
            middle(mid1, mid2, mid3),
            minOf(high1, high2, high3)
          )
        }
        low1 = low2
        high1 = high2
        mid1 = mid2
        low2 = low3
        high2 = high3
        mid2 = mid3
      }
    }
    if (isDark) {
      for (i in result.indices) result[i] = 255 - result[i]
    }
    return BarcodeImage(width, height, result)
  }

  private fun deskew(): BarcodeImage? {
    // The dominant gradient points across the bars. Skip images with no clear direction.
    val step = maxOf(1, maxOf(width, height) / 512)
    var xx = 0.0
    var yy = 0.0
    var xy = 0.0
    for (y in 1 until height - 1 step step) {
      for (x in 1 until width - 1 step step) {
        val i = y * width + x
        val a = pixels[i + width + 1] - pixels[i - width - 1]
        val b = pixels[i - width + 1] - pixels[i + width - 1]
        val dx = a + b + 2 * (pixels[i + 1] - pixels[i - 1])
        val dy = a - b + 2 * (pixels[i + width] - pixels[i - width])
        xx += dx * dx
        yy += dy * dy
        xy += dx * dy
      }
    }
    if (xx + yy < 1 || hypot(xx - yy, 2 * xy) < 0.5 * (xx + yy)) return null
    val angle = Math.toDegrees(0.5 * atan2(2 * xy, xx - yy)).toFloat()
    val aligned = toBitmap().useBitmap { source ->
      createBitmap(width, height).applyCanvas {
        drawColor(Color.WHITE)
        rotate(-angle, width / 2f, height / 2f)
        drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
      }.useBitmap { from(it) }
    }
    return BarcodeImage(width, height, aligned.pixels.blur(width, height, 5))
  }

  private fun threshold(inverted: Boolean): BarcodeImage {
    val radius = (minOf(width, height) / 12).coerceIn(7, 75)
    val values = if (inverted) IntArray(pixels.size) { 255 - pixels[it] } else pixels
    val mean = values.blur(1, width, radius).blur(width, height, radius)
    for (i in values.indices) mean[i] = if (values[i] > mean[i] - 4) 255 else 0
    return BarcodeImage(width, height, mean)
  }

  private fun sharpen() {
    var blurred = pixels
    repeat(3) {
      val radius = if (it == 0) 2 else 3
      blurred = blurred.blur(1, width, radius).blur(width, height, radius)
    }
    for (i in pixels.indices) pixels[i] = (3 * pixels[i] - 2 * blurred[i]).coerceIn(0, 255)
  }

  private fun enlarge(normalize: Boolean): BarcodeImage {
    val input = if (normalize) {
      IntArray(pixels.size) { ((pixels[it] - low) * 255 + (high - low) / 2) / (high - low) }
    } else pixels
    val rows = IntArray(width * height * 2)
    val result = IntArray(rows.size * 2)
    for (y in 0 until height) {
      input.doubleSize(y * width, 1, width, rows, y * width * 2)
    }
    for (x in 0 until width * 2) {
      rows.doubleSize(x, width * 2, height, result, x)
    }
    return BarcodeImage(width * 2, height * 2, result)
  }

  companion object {
    fun from(bitmap: Bitmap): BarcodeImage {
      val width = bitmap.width
      val height = bitmap.height
      val pixels = IntArray(width * height)
      bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
      for (i in pixels.indices) {
        val color = pixels[i]
        pixels[i] = (77 * Color.red(color) + 150 * Color.green(color) + 29 * Color.blue(color) + 128) shr 8
      }
      return BarcodeImage(width, height, pixels)
    }

    fun from(image: ImageProxy): BarcodeImage {
      val plane = image.planes.first()
      val crop = image.cropRect
      val width = crop.width()
      val height = crop.height()
      val pixels = IntArray(width * height)
      val buffer = plane.buffer.duplicate()
      val stride = plane.pixelStride
      val row = ByteArray((width - 1) * stride + 1)
      for (y in 0 until height) {
        buffer.position((crop.top + y) * plane.rowStride + crop.left * stride)
        buffer.get(row)
        for (x in 0 until width) pixels[y * width + x] = row[x * stride].toInt() and 0xff
      }
      return BarcodeImage(width, height, pixels)
    }
  }
}

private fun middle(a: Int, b: Int, c: Int) = a + b + c - minOf(a, b, c) - maxOf(a, b, c)

private fun IntArray.blur(stride: Int, length: Int, radius: Int): IntArray {
  val result = IntArray(size)
  for (line in 0 until size / length) {
    val start = if (stride == 1) line * length else line
    var sum = this[start] * radius
    for (i in 0..radius) sum += this[start + minOf(i, length - 1) * stride]
    for (i in 0 until length) {
      result[start + i * stride] = (sum + radius) / (2 * radius + 1)
      sum += this[start + minOf(i + radius + 1, length - 1) * stride]
      sum -= this[start + maxOf(0, i - radius) * stride]
    }
  }
  return result
}

// Separable bicubic interpolation at quarter-pixel offsets, with replicated edges.
private fun IntArray.doubleSize(start: Int, stride: Int, length: Int, output: IntArray, offset: Int) {
  for (i in 0 until length) {
    val index = start + i * stride
    val center = this[index] * 225 + 128
    val left = this[maxOf(start, index - stride)]
    val right = this[start + minOf(length - 1, i + 1) * stride]
    val a = center + 67 * left - 27 * right - 9 * this[maxOf(start, index - 2 * stride)]
    val b = center + 67 * right - 27 * left - 9 * this[start + minOf(length - 1, i + 2) * stride]
    output[offset + 2 * i * stride] = (a shr 8).coerceIn(0, 255)
    output[offset + (2 * i + 1) * stride] = (b shr 8).coerceIn(0, 255)
  }
}