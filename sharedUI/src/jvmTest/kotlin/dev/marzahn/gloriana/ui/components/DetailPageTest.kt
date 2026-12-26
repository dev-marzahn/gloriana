package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.in_progress
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.assertEvenGutters
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val Phone = 400.dp
private val Desktop = 1280.dp

@OptIn(ExperimentalTestApi::class)
class DetailPageTest {
  private fun ComposeUiTest.page(
    width: Dp,
    shown: BackButtonShown,
    exit: PageExit = PageExit.None,
    content: @Composable () -> Unit = {},
  ) {
    setContent {
      GlorianaTheme(WidthClass.of(width)) {
        DetailPage(PageBack("All Presets", onBack = {}, shown, exit)) { content() }
      }
    }
  }

  private fun ComposeUiTest.count(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().size

  @HeavyUi
  @Test
  fun theBackButtonShowsBelowTheWorkbench() = runComposeUiTest {
    page(Phone, BackButtonShown.BelowTheWorkbench)

    assertEquals(1, count("All Presets"))
  }

  @HeavyUi
  @Test
  fun theWorkbenchHidesTheBackButtonUnlessThePageAsksForItOnEveryWidth() {
    runComposeUiTest {
      page(Desktop, BackButtonShown.BelowTheWorkbench)
      assertEquals(0, count("All Presets"))
    }
    runComposeUiTest {
      page(Desktop, BackButtonShown.OnEveryWidth)
      assertEquals(1, count("All Presets"))
    }
  }

  @HeavyUi
  @Test
  fun onTheWorkbenchAPageWithAnExitShowsItBesideTheBackButtonAskedForOnEveryWidth() = runComposeUiTest {
    var exited = false
    page(Desktop, BackButtonShown.OnEveryWidth, PageExit.To("Skip setup") { exited = true })

    assertEquals(1, count("All Presets"))
    onNodeWithText("Skip setup").performClick()
    assertTrue(exited)
  }

  @HeavyUi
  @Test
  fun aLongBackLabelEllipsizesBeforeTheExitButton() = runComposeUiTest {
    val longLabel = "A very long back destination title that would otherwise reach the exit button"
    setContent {
      GlorianaTheme(WidthClass.of(Phone)) {
        DetailPage(PageBack(longLabel, onBack = {}, exit = PageExit.To("Skip setup") {})) {}
      }
    }

    val back = onNodeWithText(longLabel).getBoundsInRoot()
    val exit = onNodeWithText("Skip setup").getBoundsInRoot()
    assertEquals(1, textLayoutOf(longLabel).lineCount)
    assertTrue(back.right <= exit.left, "back ended at ${back.right}, exit started at ${exit.left}")
  }

  @HeavyUi
  @Test
  fun theContentKeepsTheSameGutterOnBothSides() {
    listOf(Phone, Desktop).forEach { width ->
      runComposeUiTest {
        page(width, BackButtonShown.OnEveryWidth) { Text("Body", Modifier.fillMaxWidth()) }

        assertEvenGutters(onRoot().getBoundsInRoot(), onNodeWithText("Body").getBoundsInRoot(), "$width: the content")
      }
    }
  }

  @HeavyUi
  @Test
  fun theKeyboardInsetShrinksTheScrolledAreaSoAFocusedFieldScrollsAboveIt() = runComposeUiTest {
    val inspecting = isDebugInspectorInfoEnabled
    isDebugInspectorInfoEnabled = true
    try {
      page(Phone, BackButtonShown.BelowTheWorkbench)
      val outward = generateSequence(onNode(hasScrollAction()).fetchSemanticsNode().layoutInfo) { it.parentInfo }
        .flatMap { layout -> layout.getModifierInfo().asReversed() }
        .map { (it.modifier as? InspectableValue)?.nameFallback }
        .toList()
      assertTrue(outward.indexOf("scroll") in 0 until outward.indexOf("imePadding"), outward.toString())
    } finally {
      isDebugInspectorInfoEnabled = inspecting
    }
  }

  @HeavyScreenshot
  @Test
  fun theBackArrowGlyphLinesUpWithTheContent() = runComposeUiTest {
    page(Phone, BackButtonShown.BelowTheWorkbench) { Text("Body") }

    val contentStart = onNodeWithText("Body").getBoundsInRoot().left
    assertOn(contentStart, inkOf(hasText("All Presets") and hasClickAction()).start, "back arrow ink start")
  }

  @HeavyUi
  @Test
  fun tappingTheBackLabelGoesBack() = runComposeUiTest {
    var wentBack = false
    setContent {
      GlorianaTheme(WidthClass.of(Phone)) { DetailPage(PageBack("All Presets", onBack = { wentBack = true })) {} }
    }

    onNodeWithText("All Presets").performClick()

    assertTrue(wentBack)
  }

  @HeavyUi
  @Test
  fun anUnnamedPageShowsItsPlaceholder() = runComposeUiTest {
    page(Phone, BackButtonShown.BelowTheWorkbench) {
      val name = PageName.of("  ", placeholder = "New Connection")
      DetailHeader(Res.drawable.ic_hub, name, meta = { Text("Not saved yet") })
    }

    assertEquals(1, count("New Connection"))
  }

  @HeavyUi
  @Test
  fun aSavingPageKeepsItsSaveLabelSaysItIsBusyAndCantSaveAgain() = runComposeUiTest {
    page(Phone, BackButtonShown.BelowTheWorkbench) { SaveButton(saving = true, enabled = false, onSave = {}) }

    onNodeWithText(runBlocking { getString(Res.string.save) })
      .assertIsNotEnabled()
      .assert(hasStateDescription(runBlocking { getString(Res.string.in_progress) }))
  }

  @HeavyUi
  @Test
  fun aTilelessHeaderAlignsItsTitleWithTheContent() = runComposeUiTest {
    page(Phone, BackButtonShown.BelowTheWorkbench) {
      DetailHeader(
        name = PageName.Unnamed("Unnamed entry"),
        meta = { Text("Entry 1 of 2") },
      )
      Text("Body")
    }

    assertEquals(onNodeWithText("Body").getBoundsInRoot().left, onNodeWithText("Unnamed entry").getBoundsInRoot().left)
  }
}
