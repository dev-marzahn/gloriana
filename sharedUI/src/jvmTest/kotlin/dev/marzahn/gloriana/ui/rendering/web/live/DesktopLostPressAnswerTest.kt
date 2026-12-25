package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.IntOffset
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.indexWebDetails
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.evaluateOnceInPageOrNull
import dev.marzahn.gloriana.ui.rendering.web.fakeDesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.dsl.koinApplication
import java.awt.event.MouseEvent
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val PRESS_X = 40
private const val PRESS_Y = 12
private const val PAGE_HTML = "<details open><summary>Status</summary>A</details>"

private val PageLimits = ScriptLimits(perCall = 5.seconds, perTask = 10.seconds, memoryBytes = 8L * 1024 * 1024)
private val Status = BlockKind.Html("Status")

private fun pageWithOpenSection(id: String) = """
  globalThis.window = globalThis;
  window.scrollY = 0;
  const box = { scrollHeight: 240, clientHeight: 240, getBoundingClientRect: () => ({ top: 0, height: 240 }) };
  const section = { open: true, getAttribute: () => '$id', setAttribute: () => {} };
  const row = { parentElement: section };
  const summary = { closest: selector => selector.startsWith('details') ? row : null };
  globalThis.section = section;
  globalThis.document = {
    documentElement: box, body: box, elementFromPoint: () => summary,
    querySelectorAll: selector => selector.includes('"$id"') ? [section] : [],
  };
  'ready'
""".trimIndent()

private object DefaultTouch : ViewConfiguration {
  override val longPressTimeoutMillis = 500L
  override val doubleTapTimeoutMillis = 300L
  override val doubleTapMinTimeMillis = 40L
  override val touchSlop = 8f
}

private object NoNodes : AbstractApplier<Unit>(Unit) {
  override fun insertTopDown(index: Int, instance: Unit) = Unit
  override fun insertBottomUp(index: Int, instance: Unit) = Unit
  override fun remove(index: Int, count: Int) = Unit
  override fun move(from: Int, to: Int, count: Int) = Unit
  override fun onClear() = Unit
}

private class MouseRelease(val x: Int, val y: Int, val heldFor: Duration)

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLostPressAnswerTest {
  private class PageLosingAnswers(private val session: ScriptSession, private var answersToLose: Int) {
    val sectionOpen: Boolean get() = run("String(section.open)").toBooleanStrict()

    fun run(script: String): String = runBlocking {
      assertIs<ScriptResult.Value<String>>(session.evaluate(script)).value
    }

    fun toggleSection(open: Boolean) {
      run("section.open = $open; 'toggled'")
    }

    fun answer(params: String?): CompletableFuture<String> {
      val call = Json.parseToJsonElement(requireNotNull(params)).jsonObject
      val expression = call.getValue("expression").jsonPrimitive.content
      val answer = run("JSON.stringify({ result: { value: $expression } })")
      return if (answersToLose-- > 0) CompletableFuture() else CompletableFuture.completedFuture(answer)
    }
  }

  private val details = indexWebDetails(RenderTree(PAGE_HTML), "Details")
  private val sectionId = details.kinds.keys.single()
  private var remembered by mutableStateOf(emptyMap<BlockKind, Boolean>())
  private val sections = derivedStateOf {
    LiveSections(details, BlockStates(remembered) { kind, open -> remembered = remembered + (kind to open) })
  }
  private val request = LiveWebRequest(
    page = WebPage(html = PAGE_HTML, remoteImages = AllowedWebImages.Empty),
    environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 320,
      loadImages = false,
    ),
    javaScriptRequested = false,
    sections = SectionInput(sections, SectionToggles.of(motion = null)),
  )

  private fun withPage(
    answersToLose: Int = 1,
    block: suspend TestScope.(PageLosingAnswers, DesktopWebRenderer) -> Unit,
  ) = runTest {
    val app = koinApplication { modules(scriptEngineModule) }
    try {
      app.koin.get<ScriptEngine>().open(PageLimits).use { session ->
        val page = PageLosingAnswers(session, answersToLose)
        page.run(pageWithOpenSection(sectionId))
        val renderer = fakeDesktopWebRenderer { _, params -> page.answer(params) }
        try {
          block(page, renderer)
        } finally {
          renderer.destroy()
        }
      }
    } finally {
      app.close()
    }
  }

  private suspend fun TestScope.withDesktopTaps(
    renderer: DesktopWebRenderer,
    coordinated: Boolean,
    block: suspend (SectionTaps) -> Unit,
  ) {
    val session = DesktopLiveSession().also { it.renderer = renderer }
    val recomposer = Recomposer(coroutineContext)
    val composition = Composition(NoNodes, recomposer)
    try {
      var taps: SectionTaps? = null
      composition.setContent {
        CompositionLocalProvider(LocalViewConfiguration provides DefaultTouch) {
          taps = request.rememberDesktopSectionTaps(session, coordinated)
        }
      }
      block(assertNotNull(taps))
    } finally {
      composition.dispose()
      recomposer.cancel()
    }
  }

  private fun SectionTaps.tap(): SectionTap {
    val position = Offset(PRESS_X.toFloat(), PRESS_Y.toFloat())
    start(position, 0L)
    return assertNotNull(finish(position, 30L))
  }

  private fun TestScope.tapCoordinated(taps: SectionTaps): List<MouseRelease> {
    val released = mutableListOf<MouseRelease>()
    val pressed = testTimeSource.markNow()
    val releases = DesktopReleaseCoordinator(
      sendMouseEvent = {
        if (it.id == MouseEvent.MOUSE_RELEASED) released += MouseRelease(it.x, it.y, pressed.elapsedNow())
      },
      onTap = {},
      coordinated = true,
      scope = this,
    )
    releases.handle(taps.tap(), wasDown = true, at = IntOffset(PRESS_X, PRESS_Y), uptime = 30L)
    testScheduler.advanceUntilIdle()
    return released
  }

  @Test
  fun `a coordinated tap whose first answer is lost closes its section in the app, not only in the page`() =
    withPage { page, renderer ->
      withDesktopTaps(renderer, coordinated = true) { taps ->
        val release = tapCoordinated(taps).single()

        assertEquals(mapOf<BlockKind, Boolean>(Status to false), remembered)
        assertEquals(false, page.sectionOpen)
        assertEquals(-1 to -1, release.x to release.y)
      }
    }

  @Test
  fun `a press whose every answer is lost goes to the page within five seconds and leaves one entry`() =
    withPage(answersToLose = Int.MAX_VALUE) { _, renderer ->
      withDesktopTaps(renderer, coordinated = true) { taps ->
        RecordedFallbacks().use { fallbacks ->
          val release = tapCoordinated(taps).single()

          assertEquals(PRESS_X to PRESS_Y, release.x to release.y)
          assertTrue(release.heldFor <= 5.seconds, "held for ${release.heldFor}")
          assertContains(fallbacks.entries.single(), "LostDevToolsResultException")
        }
      }
    }

  @Test
  fun `a closing script the page answers without a value leaves no entry`() =
    withPage(answersToLose = 0) { page, renderer ->
      RecordedFallbacks().use { fallbacks ->
        val close = SectionTapScripts.apply(mapOf(sectionId to false), toggledByThePage = null)

        assertNull(renderer.evaluateOnceInPageOrNull(close))
        assertEquals(false, page.sectionOpen)
        assertEquals(emptyList(), fallbacks.entries)
      }
    }

  @Test
  fun `a tap the page toggled itself is remembered as it was at the press when its first answer is lost`() =
    withPage { page, renderer ->
      withDesktopTaps(renderer, coordinated = false) { taps ->
        taps.tap().commitNative()
        page.toggleSection(open = false)
        testScheduler.advanceUntilIdle()

        assertEquals(mapOf<BlockKind, Boolean>(Status to false), remembered)
      }
    }

  @Test
  fun `a closing script whose answer is lost leaves a section opened since alone`() = withPage { page, renderer ->
    val close = SectionTapScripts.apply(mapOf(sectionId to false), toggledByThePage = null)
    val closing = launch { renderer.evaluateOnceInPageOrNull(close) }
    testScheduler.runCurrent()
    assertEquals(false, page.sectionOpen)

    page.toggleSection(open = true)
    closing.join()

    assertEquals(true, page.sectionOpen)
  }
}
