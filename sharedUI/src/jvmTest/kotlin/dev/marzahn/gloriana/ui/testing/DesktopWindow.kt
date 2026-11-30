package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.Composable
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import org.jetbrains.skiko.SkiaLayer
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.awt.Component
import java.awt.Container
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.event.KeyEvent
import javax.accessibility.AccessibleAction
import javax.accessibility.AccessibleComponent
import javax.accessibility.AccessibleContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val PollInterval = 10.milliseconds
private val DefaultPatience = 5.seconds
private const val MERGED_TEXT_SEPARATOR = ", "

class DesktopWindow private constructor(private val window: ComposeWindow) : AutoCloseable {
  fun pressKey(keyCode: Int) {
    val compose = onEdt { skiaLayer().also { if (!it.isFocusOwner) it.requestFocus() } }
    assumeTrue(holdsWithin(DefaultPatience) { compose.isFocusOwner }, "a desktop window needs keyboard focus")
    onEdt {
      val owner = window.focusOwner
      for (id in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
        owner.dispatchEvent(KeyEvent(owner, id, System.currentTimeMillis(), 0, keyCode, KeyEvent.CHAR_UNDEFINED))
      }
    }
  }

  fun focus(name: String) {
    awaitUntil("$name can take the focus") { componentNamed(name) != null }
    onEdt { checkNotNull(componentNamed(name)).requestFocus() }
  }

  fun awaitUntil(what: String, patience: Duration = DefaultPatience, condition: () -> Boolean) {
    check(holdsWithin(patience, condition)) { "Timed out after $patience waiting until $what" }
  }

  private fun holdsWithin(patience: Duration, condition: () -> Boolean): Boolean {
    val deadline = TimeSource.Monotonic.markNow() + patience
    while (!onEdt(condition)) {
      if (deadline.hasPassedNow()) return false
      Thread.sleep(PollInterval.inWholeMilliseconds)
    }
    return true
  }

  fun <T> onUiThread(block: () -> T): T = onEdt(block)

  fun shows(name: String): Boolean = onEdt { accessibles().any { it.accessibleName == name } }

  fun click(name: String) {
    awaitUntil("$name can be clicked") { actionNamed(name) != null }
    onEdt { checkNotNull(actionNamed(name)).doAccessibleAction(0) }
  }

  override fun close() = onEdt { window.dispose() }

  private fun actionNamed(name: String): AccessibleAction? =
    accessibles().filter { it.firstMergedText() == name }.firstNotNullOfOrNull { it.accessibleAction }

  private fun AccessibleContext.firstMergedText(): String? = accessibleName?.substringBefore(MERGED_TEXT_SEPARATOR)

  private fun accessibles(): Sequence<AccessibleContext> = window.accessibleContext.withDescendants()

  private fun AccessibleContext.withDescendants(): Sequence<AccessibleContext> = sequenceOf(this) +
    (0 until accessibleChildrenCount).asSequence()
      .mapNotNull { getAccessibleChild(it)?.accessibleContext }
      .flatMap { it.withDescendants() }

  private fun skiaLayer(): SkiaLayer = window.contentPane.layers().filterIsInstance<SkiaLayer>().single()

  private fun Container.layers(): Sequence<Component> =
    components.asSequence().flatMap { child -> sequenceOf(child) + ((child as? Container)?.layers().orEmpty()) }

  private fun componentNamed(name: String): AccessibleComponent? =
    accessibles().firstNotNullOfOrNull { it.takeIf { it.firstMergedText() == name }?.accessibleComponent }

  companion object {
    fun open(size: DpSize, content: @Composable () -> Unit): DesktopWindow {
      assumeFalse(GraphicsEnvironment.isHeadless(), "a desktop window needs a display")
      val window = onEdt {
        ComposeWindow().apply {
          setSize(size.width.value.toInt(), size.height.value.toInt())
          setContent { content() }
          isVisible = true
          toFront()
          requestFocus()
        }
      }
      return DesktopWindow(window)
    }

    private fun <T> onEdt(block: () -> T): T {
      if (EventQueue.isDispatchThread()) return block()
      var result: Result<T>? = null
      EventQueue.invokeAndWait { result = runCatching(block) }
      return checkNotNull(result).getOrThrow()
    }
  }
}

fun <T> withDesktopWindow(size: DpSize, content: @Composable () -> Unit, test: DesktopWindow.() -> T): T =
  DesktopWindow.open(size, content).use(test)
