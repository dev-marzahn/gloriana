package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.TEXT_CONTRAST
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.assertAtLeast
import dev.marzahn.gloriana.ui.testing.strongestContrastWithCorner
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test

private const val NAME = "Aria"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FullScreenAvatarContrastTest {
  private var dark by mutableStateOf(false)

  private fun whitePicture(width: Int, height: Int): ImageBitmap = ImageBitmap(width, height).also {
    Canvas(it).drawRect(Rect(0f, 0f, width.toFloat(), height.toFloat()), Paint().apply { color = Color.White })
  }

  @Test
  fun theTopBarReadsOverAWhitePictureInBothModes() = runComposeUiTest {
    val closeLabel = runBlocking { getString(Res.string.close) }
    setContent {
      val window = LocalWindowInfo.current.containerSize
      val picture = remember(window) { whitePicture(window.width.coerceAtLeast(1), window.height.coerceAtLeast(1)) }
      WithoutSystemBars {
        GlorianaTheme(WidthClass.Compact, dark = dark) {
          FullScreenAvatar(name = NAME, bitmap = picture, onClose = {})
        }
      }
    }
    for (mode in listOf(false, true)) {
      dark = mode
      waitForIdle()
      val label = if (mode) "dark" else "light"
      val close = onNodeWithContentDescription(closeLabel).captureToImage().toPixelMap()
      assertAtLeast("$label close icon", close.strongestContrastWithCorner(), GRAPHIC_CONTRAST)
      val name = onNodeWithText(NAME).captureToImage().toPixelMap()
      assertAtLeast("$label name", name.strongestContrastWithCorner(), TEXT_CONTRAST)
    }
  }
}
