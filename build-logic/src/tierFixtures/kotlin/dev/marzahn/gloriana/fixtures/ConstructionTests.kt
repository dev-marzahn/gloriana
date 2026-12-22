package dev.marzahn.gloriana.fixtures

import androidx.compose.ui.awt.ComposeWindow
import javax.swing.SwingUtilities
import kotlin.test.Test

fun <T> built(create: () -> T): T = create()

class WindowOwner {
  private val window = built { ComposeWindow() }
}

class SharedWindowOwner {
  private companion object {
    val window = built { ComposeWindow() }
  }
}

class Opening : Runnable {
  override fun run() = ComposeWindow().dispose()
}

class DrawsInAnEagerField {
  private val window = built { ComposeWindow() }

  @Test
  fun plainBody() = Unit
}

class DrawsInAnInitBlock {
  init {
    built { ComposeWindow() }
  }

  private val name = StringBuilder("a")

  @Test
  fun plainBody() = Unit
}

class DrawsThroughClasses {
  @Test
  fun aField() = check(WindowOwner() != WindowOwner())

  @Test
  fun aCompanionField() = check(SharedWindowOwner() != SharedWindowOwner())

  @Test
  fun aLibraryCallback() = SwingUtilities.invokeAndWait(Opening())
}

class DrawsWhenAFieldIsUsed {
  private val open = { ComposeWindow() }
  private val opening = Opening()
  private val show = ComposeStage()::show
  private val window by lazy(LazyThreadSafetyMode.NONE) { ComposeWindow() }

  @Test
  fun aStoredLambda() = open().dispose()

  @Test
  fun aStoredObject() = SwingUtilities.invokeAndWait(opening)

  @Test
  fun aStoredReference() = show()

  @Test
  fun aLazyField() = window.dispose()

  @Test
  fun none() = Unit
}

class DrawsInACapturedVariable {
  @Test
  fun drawingCapture() {
    var open: (() -> Unit)? = null
    open = { ComposeWindow().dispose() }
    built { open?.invoke() }
  }

  @Test
  fun plainCapture() {
    var last: String? = null
    built { last = "a" }
    check(last == "a")
  }
}

class OptionalWindow(val window: ComposeWindow?) {
  constructor() : this(ComposeWindow())
}

class DrawsInOneConstructor {
  @Test
  fun drawingConstructor() = check(OptionalWindow().window != null)

  @Test
  fun plainConstructor() = check(OptionalWindow(null).window == null)
}
