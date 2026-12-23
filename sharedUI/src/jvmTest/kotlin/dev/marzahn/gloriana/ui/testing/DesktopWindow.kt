package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.Composable
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import org.jetbrains.skiko.SkiaLayer
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.event.KeyEvent
import javax.accessibility.AccessibleAction
import javax.accessibility.AccessibleComponent
import javax.accessibility.AccessibleContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val DefaultPatience = 5.seconds
private const val MERGED_TEXT_SEPARATOR = ", "

class DesktopWindow private constructor(private val window: ComposeWindow) : AutoCloseable {
  fun pressKey(keyCode: Int) {
    val compose = onEventThread { skiaLayer().also { if (!it.isFocusOwner) it.requestFocus() } }
    val focused = becomesTrueOnEventThread(DefaultPatience) { compose.isFocusOwner }
    assumeTrue(focused, "a desktop window needs keyboard focus")
    onEventThread {
      val owner = window.focusOwner
      for (id in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
        owner.dispatchEvent(KeyEvent(owner, id, System.currentTimeMillis(), 0, keyCode, KeyEvent.CHAR_UNDEFINED))
      }
    }
  }

  fun focus(name: String) {
    awaitUntil("$name can take the focus") { componentNamed(name) != null }
    onEventThread { checkNotNull(componentNamed(name)).requestFocus() }
  }

  fun awaitUntil(what: String, patience: Duration = DefaultPatience, condition: () -> Boolean) {
    check(becomesTrueOnEventThread(patience, condition)) { "Timed out after $patience waiting until $what" }
  }

  fun <T> onUiThread(block: () -> T): T = onEventThread(block)

  fun shows(name: String): Boolean = onEventThread { accessibles().any { it.accessibleName == name } }

  fun click(name: String) {
    awaitUntil("$name can be clicked") { actionNamed(name) != null }
    onEventThread { checkNotNull(actionNamed(name)).doAccessibleAction(0) }
  }

  override fun close() = onEventThread { window.dispose() }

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
      val window = onEventThread {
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
  }
}

fun <T> withDesktopWindow(size: DpSize, content: @Composable () -> Unit, test: DesktopWindow.() -> T): T =
  DesktopWindow.open(size, content).use(test)
