package dev.marzahn.gloriana.fixtures

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import org.junit.jupiter.api.Nested
import kotlin.test.BeforeTest
import kotlin.test.Test

@Heavy
class MarkedClass {
  @Test
  fun draws() = openWindow { it.dispose() }

  @Nested
  inner class Inside {
    @Test
    fun draws() = openWindow { it.dispose() }
  }
}

@OptIn(ExperimentalTestApi::class)
class MarkedByFunction {
  private val scene by lazy { ImageComposeScene(1, 1) }

  @Heavy
  @Test
  fun markedDraws() = runComposeUiTest { waitForIdle() }

  @Test
  fun unmarkedDraws() = runComposeUiTest { waitForIdle() }

  @Test
  fun unmarkedReadsAScene() = scene.close()

  @Test
  fun plain() = check(1 + 1 == 2)
}

class DrawsThroughHelpers {
  private val stage: Stage = ComposeStage()

  @Test
  fun aFunction() = openWindow { it.dispose() }

  @Test
  fun aFunctionInsideALambda() = run(listOf({ openWindow { it.dispose() } }).single())

  @Test
  fun anInterface() = stage.show()

  @Test
  fun none() = check(stage is ComposeStage)
}

class DrawsInSetUp {
  @BeforeTest
  fun open() = openWindow { it.dispose() }

  @Test
  fun plainBody() = Unit
}

abstract class InheritedTests {
  @Test
  fun draws() = openWindow { it.dispose() }
}

@Heavy
class MarkedHeir : InheritedTests()

class UnmarkedHeir : InheritedTests()
