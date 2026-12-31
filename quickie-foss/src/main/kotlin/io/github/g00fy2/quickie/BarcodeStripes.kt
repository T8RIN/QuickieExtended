package io.github.g00fy2.quickie

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private const val STRIPE_HEIGHT = 16

internal fun restoreStripe(pixels: IntArray, width: Int, row: Int): Bitmap? {
  val start = row * width
  val end = start + width
  var low = 255
  var high = 0
  for (i in start until end) {
    low = minOf(low, pixels[i])
    high = maxOf(high, pixels[i])
  }
  if (high - low < 16) return null

  val threshold = (low + high) * 0.5f
  var crossings = 0
  for (i in start + 1 until end) {
    if ((pixels[i - 1] < threshold) != (pixels[i] < threshold)) crossings++
  }
  if (crossings < 12 || crossings > width / 3) return null

  val observed = FloatArray(width) { pixels[start + it].toFloat() }
  repeat(2) {
    var previous = observed[0]
    for (i in 1 until observed.lastIndex) {
      val current = observed[i]
      observed[i] = (previous + 2 * current + observed[i + 1]) * 0.25f
      previous = current
    }
  }

  // Estimate the Gaussian blur from the steepest edge over four pixels.
  var gradient = 0f
  for (i in 4 until width) {
    gradient = maxOf(gradient, abs(observed[i] - observed[i - 4]))
  }
  val sigma = (0.39894228f * 4 * (high - low) / gradient).roundToInt().coerceIn(1, 8)
  val weights = gaussianWeights(sigma)
  val radius = weights.lastIndex
  val min = low.toFloat()
  val max = high.toFloat()
  var current = observed.copyOf()
  var next = observed.copyOf()
  repeat(8) {
    for (i in radius until width - radius) {
      var blurred = weights[0] * current[i]
      for (j in 1..radius) {
        blurred += weights[j] * (current[i - j] + current[i + j])
      }
      next[i] = (current[i] + 1.9f * (observed[i] - blurred)).coerceIn(min, max)
    }
    val swap = current
    current = next
    next = swap
  }

  val stripe = IntArray(width * STRIPE_HEIGHT)
  for (i in 0 until width) {
    stripe[i] = if (current[i] < threshold) Color.BLACK else Color.WHITE
  }
  for (i in 1 until STRIPE_HEIGHT) {
    stripe.copyInto(stripe, destinationOffset = i * width, endIndex = width)
  }
  return Bitmap.createBitmap(stripe, width, STRIPE_HEIGHT, Bitmap.Config.ARGB_8888)
}

private fun gaussianWeights(sigma: Int): FloatArray {
  val weights = FloatArray(3 * sigma + 1)
  var total = 0f
  for (i in weights.indices) {
    val weight = exp(-0.5 * i * i / (sigma * sigma)).toFloat()
    weights[i] = weight
    total += if (i == 0) weight else 2 * weight
  }
  for (i in weights.indices) weights[i] /= total
  return weights
}