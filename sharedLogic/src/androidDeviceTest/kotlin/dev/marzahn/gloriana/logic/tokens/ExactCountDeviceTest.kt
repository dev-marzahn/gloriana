package dev.marzahn.gloriana.logic.tokens

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class ExactCountDeviceTest {
  @Test
  fun bothEncodingsLoadAndCountAsOnTheJvm() {
    val tokens = JTokkitTokens(CountCache(capacity = 10))

    assertEquals(
      goldens.map { it.counts },
      goldens.map { golden -> TokenEncoding.entries.map { tokens.count(golden.text, it) } },
    )
  }

  private class Golden(val text: String, tiktokenO200kEncodeOrdinary: Int, tiktokenCl100kEncodeOrdinary: Int) {
    val counts = listOf(tiktokenO200kEncodeOrdinary, tiktokenCl100kEncodeOrdinary)
  }

  private companion object {
    val goldens = listOf(
      Golden("我们今天去公园散步吧。", tiktokenO200kEncodeOrdinary = 9, tiktokenCl100kEncodeOrdinary = 13),
      Golden("Ünïcödé façade — naïve café", tiktokenO200kEncodeOrdinary = 10, tiktokenCl100kEncodeOrdinary = 13),
    )
  }
}
