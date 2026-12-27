package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.ui.testing.assertColorNear
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val FRAME_MILLIS = 16L
private const val SETTLE_MILLIS = 1_000L

@OptIn(ExperimentalTestApi::class)
@HeavyScreenshot
class FadingImageTest {
  @Test
  fun `the old image stays while the new one loads and fades in over it`() = runComposeUiTest {
    mainClock.autoAdvance = false
    var load by mutableStateOf<ImageLoad>(solid(Color.Red))
    val id = Uuid.random()
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = false) {
        val shown = rememberShownImage(id, load)
        FadingImage(shown, { Box(Modifier.fillMaxSize().background(Color.Green)) }, Modifier.size(40.dp)) {
          Image(it, null, Modifier.fillMaxSize())
        }
      }
    }
    mainClock.advanceTimeBy(SETTLE_MILLIS)

    load = ImageLoad.Loading
    mainClock.advanceTimeBy(SETTLE_MILLIS)
    assertColorNear(Color.Red, middle(), "while the new image loads")

    load = solid(Color.Blue)
    val frames = List((SETTLE_MILLIS / FRAME_MILLIS).toInt()) {
      mainClock.advanceTimeBy(FRAME_MILLIS)
      middle()
    }
    assertTrue(frames.any { it.red > 0f && it.blue > 0f }, "both images show in some frame: $frames")
    assertTrue(frames.all { it.green == 0f }, "the stand-in shows in no frame: $frames")
    assertColorNear(Color.Blue, frames.last(), "after the fade")
  }

  private fun ComposeUiTest.middle(): Color =
    onRoot().captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }

  private fun solid(color: Color): ImageLoad {
    val bitmap = ImageBitmap(8, 8)
    Canvas(bitmap).drawRect(0f, 0f, 8f, 8f, Paint().apply { this.color = color })
    return ImageLoad.Ready(bitmap)
  }
}
