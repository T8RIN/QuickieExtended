package io.github.g00fy2.quickie

import com.google.zxing.BarcodeFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import zxingcpp.BarcodeReader.Format
import io.github.g00fy2.quickie.config.BarcodeFormat as ScannerFormat

internal class BarcodeFormatsTest {

  @Test
  fun `empty and all formats select all supported readers`() {
    val expected = ScannerFormat.entries.mapNotNull { it.value }.toSet()
    assertEquals(expected, intArrayOf().selectedFormats())
    assertEquals(expected, intArrayOf(ScannerFormat.ALL_FORMATS.ordinal).selectedFormats())
    assertEquals(expected, intArrayOf(ScannerFormat.QR_CODE.ordinal, ScannerFormat.ALL_FORMATS.ordinal).selectedFormats())
  }

  @Test
  fun `each scanner format has a native reader`() {
    ScannerFormat.entries.forEach { format ->
      val value = format.value ?: return@forEach
      assertEquals(setOf(value), intArrayOf(format.ordinal).selectedFormats())
      assertEquals(value.name, Format.valueOf(value.name).name)
    }
  }

  @Test
  fun `restricting a scan to PDF417 and QR preserves both formats`() {
    val formats = intArrayOf(ScannerFormat.PDF417.ordinal, ScannerFormat.QR_CODE.ordinal)
    assertEquals(setOf(BarcodeFormat.PDF_417, BarcodeFormat.QR_CODE), formats.selectedFormats())
  }
}