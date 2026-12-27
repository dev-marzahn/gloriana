package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.personas.TempAvatarFiles
import dev.marzahn.gloriana.ui.testing.waitFor
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import java.awt.Color
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class AvatarFullScreenTest {
  private val files = TempAvatarFiles()

  @AfterTest
  fun cleanUp() = files.close()

  private fun imagePath(name: String, color: Color): String {
    files.png(name, color)
    return files.folder.resolve(name).toString()
  }

  @Test
  fun `an avatar still opens full screen while its replacement image loads`() = runComposeUiTest {
    val id = Uuid.random()
    val replacement = imagePath("second.png", Color.BLUE)
    var avatarPath by mutableStateOf(imagePath("first.png", Color.RED))
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Avatar(id, "Wren", AvatarSize.Header, avatarPath = avatarPath, onOpenFullScreen = {})
      }
    }
    waitFor(hasClickAction())

    mainClock.autoAdvance = false
    avatarPath = replacement
    mainClock.advanceTimeByFrame()

    onNode(hasClickAction()).assertExists()
  }
}
