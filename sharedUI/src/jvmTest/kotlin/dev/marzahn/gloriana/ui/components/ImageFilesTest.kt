package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val IMAGE_WAIT_MILLIS = 5_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ImageFilesTest {
  @Test
  fun failedRemoteFetchIsNotCachedAndRetryShowsImage() = runComposeUiTest {
    val validPng = tinyPngBytes()
    var shouldSucceed = false
    var attempts = 0
    var mount by mutableIntStateOf(0)
    var latest: ImageLoad = ImageLoad.Loading

    setContent {
      key(mount) {
        val load by rememberRemoteImage("https://example.invalid/retry-avatar.png", maxSidePx = 64) {
          attempts += 1
          if (shouldSucceed) validPng else null
        }
        latest = load
      }
    }

    waitUntil(timeoutMillis = IMAGE_WAIT_MILLIS) { latest is ImageLoad.Missing }
    assertEquals(1, attempts)

    shouldSucceed = true
    mount += 1
    waitUntil(timeoutMillis = IMAGE_WAIT_MILLIS) { latest is ImageLoad.Ready }
    assertEquals(2, attempts)
    assertIs<ImageLoad.Ready>(latest)
  }

  @Test
  fun undecodableRemoteBytesAreCachedAsFailed() = runComposeUiTest {
    var attempts = 0
    var mount by mutableIntStateOf(0)
    var latest: ImageLoad = ImageLoad.Loading

    setContent {
      key(mount) {
        val load by rememberRemoteImage("https://example.invalid/corrupt-avatar.png", maxSidePx = 64) {
          attempts += 1
          byteArrayOf(1, 2, 3, 4)
        }
        latest = load
      }
    }

    waitUntil(timeoutMillis = IMAGE_WAIT_MILLIS) { latest is ImageLoad.Missing }
    assertEquals(1, attempts)

    mount += 1
    waitForIdle()
    assertIs<ImageLoad.Missing>(latest)
    assertEquals(1, attempts)
  }
}

private fun tinyPngBytes(): ByteArray {
  val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)
  return ByteArrayOutputStream().use { out ->
    ImageIO.write(image, "png", out)
    out.toByteArray()
  }
}
