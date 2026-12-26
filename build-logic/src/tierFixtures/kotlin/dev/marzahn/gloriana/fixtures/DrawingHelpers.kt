package dev.marzahn.gloriana.fixtures

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import org.junit.jupiter.api.Tag

@Tag("heavy")
@Tag("ui")
annotation class Heavy

fun <T> openWindow(use: (ComposeWindow) -> T): T = use(ComposeWindow())

interface Stage {
  fun show()
}

@OptIn(ExperimentalTestApi::class)
class ComposeStage : Stage {
  override fun show() = runComposeUiTest { waitForIdle() }
}
