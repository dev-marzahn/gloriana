package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.picker.PickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.model_picker_all
import dev.marzahn.gloriana.ui.resources.pick_model_title
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.picker_clear_search
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val models = listOf(
  HostModel("gpt-small", "Small", 8_000),
  HostModel("llama-3-70b", "Llama 3 70B", null),
  HostModel("mistral-7b", null, null),
)

@OptIn(ExperimentalTestApi::class)
class ModelPickerTest {
  private var picked: HostModel? = null
  private var dismissed = 0

  private fun ComposeUiTest.show(current: String = "mistral-7b", width: Dp = 400.dp, height: Dp = 800.dp) =
    setContent {
      Box(Modifier.size(width, height)) {
        WithoutSystemBars {
          GlorianaTheme(WidthClass.of(width)) {
            ModelPicker("api.example.com", ModelList.Listed(models), current, { picked = it }, {}, { dismissed++ })
          }
        }
      }
    }

  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private var inspecting = false

  @BeforeTest
  fun inspectModifiers() {
    inspecting = isDebugInspectorInfoEnabled
    isDebugInspectorInfoEnabled = true
  }

  @AfterTest
  fun stopInspecting() {
    isDebugInspectorInfoEnabled = inspecting
  }

  private fun ComposeUiTest.pickerHeight(): Dp {
    val title = onNodeWithText(text(Res.string.pick_model_title)).fetchSemanticsNode().layoutInfo
    val list = onNode(hasScrollToIndexAction()).fetchSemanticsNode().layoutInfo
    val aboveTitle = ancestry(title).toSet()
    val container = ancestry(list).first { it in aboveTitle }
    val painted = container.getModifierInfo()
      .single { (it.modifier as? InspectableValue)?.nameFallback == "background" }
    return with(density) { painted.coordinates.size.height.toDp() }
  }

  private fun ComposeUiTest.windowHeight(): Dp =
    onNode(isRoot() and hasAnyDescendant(hasText(text(Res.string.pick_model_title)))).getUnclippedBoundsInRoot().height

  private fun ancestry(node: LayoutInfo) = generateSequence(node) { it.parentInfo }

  @HeavyUi
  @Test
  fun `on compact the picker is a full-height page with back`() = runComposeUiTest {
    show()
    onNodeWithContentDescription(text(Res.string.close)).assertDoesNotExist()
    assertEquals(windowHeight(), pickerHeight())
    onNodeWithContentDescription(text(Res.string.picker_back)).performClick()
    assertEquals(1, dismissed)
  }

  @HeavyUi
  @Test
  fun `on medium and expanded the picker sits in the dialog container with close`() {
    listOf(700.dp, 1000.dp).forEach { width ->
      runComposeUiTest {
        show(width = width, height = 900.dp)
        onNodeWithContentDescription(text(Res.string.picker_back)).assertDoesNotExist()
        val tall = pickerHeight()
        assertTrue(tall < windowHeight(), "$width wide: the dialog fills the window, $tall tall")
        onNodeWithContentDescription(text(Res.string.close)).performClick()
        assertEquals(1, dismissed, "$width wide")
        dismissed = 0
      }
    }
  }

  @HeavyUi
  @Test
  fun `without a search the picked model leads under Picked, then every model in the host's order`() =
    runComposeUiTest {
      show()
      onNodeWithText(text(Res.string.picker_picked)).assertExists()
      onNodeWithText(text(Res.string.model_picker_all, 3)).assertExists()
      assertEquals(2, onAllNodesWithText("mistral-7b").fetchSemanticsNodes().size)
    }

  @HeavyUi
  @Test
  fun `a row shows the host's name with the id under it`() = runComposeUiTest {
    show()
    onNodeWithText("Llama 3 70B").assertExists()
    onNodeWithText("llama-3-70b").assertExists()
    onAllNodesWithText("mistral-7b")[0].assertIsSelected()
  }

  @HeavyUi
  @Test
  fun `the search matches the name or the id`() = runComposeUiTest {
    show()
    onNode(hasText("Search 3 models")).performTextInput("llama 3")
    onNodeWithText("llama-3-70b").assertExists()
    assertEquals(0, onAllNodesWithText("gpt-small").fetchSemanticsNodes().size)
  }

  @HeavyUi
  @Test
  fun `a tap picks the host's model`() = runComposeUiTest {
    show()
    onNodeWithText("Small").performClick()
    assertEquals(models.first(), picked)
  }

  @HeavyUi
  @Test
  fun `no match says so and Clear search shows every model again`() = runComposeUiTest {
    show()
    onNode(hasText("Search 3 models")).performTextInput("qwen")
    onNodeWithText("No models match \"qwen\".").assertExists()
    onNodeWithText(text(Res.string.picker_clear_search)).performClick()
    onNodeWithText("gpt-small").assertExists()
  }

  @HeavyUi
  @Test
  fun `a search counts its matches out of all models`() = runComposeUiTest {
    show()
    onNode(hasText("Search 3 models")).performTextInput("7")
    onNodeWithText(text(Res.string.picker_count, 2, 3)).assertExists()
  }

  @HeavyUi
  @Test
  fun `the match is in the accent at weight 600 in the name and the id`() = runComposeUiTest {
    var accent = Color.Unspecified
    setContent {
      WithoutSystemBars {
        GlorianaTheme(WidthClass.Compact) {
          accent = GlorianaTheme.colors.accentText
          ModelPicker("api.example.com", ModelList.Listed(models), "mistral-7b", { picked = it }, {}, {})
        }
      }
    }
    onNode(hasText("Search 3 models")).performTextInput("llama")
    listOf("Llama 3 70B", "llama-3-70b").forEach { text ->
      val shown = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        .config[SemanticsProperties.Text].single()
      val strong = shown.spanStyles.filter { it.item.fontWeight == FontWeight.W600 }
      assertEquals(listOf(0 until 5), strong.map { it.start until it.end }, shown.text)
      assertEquals(accent, strong.single().item.color, shown.text)
    }
  }

  @Test
  fun `the picked model leads until a search keeps the host's order`() {
    val browsing = assertIs<PickerList.Browsing<HostModel>>(modelOptions(models, " mistral-7b ").listFor(""))
    assertEquals("mistral-7b", browsing.current?.item?.id)
    assertEquals(listOf("gpt-small", "llama-3-70b", "mistral-7b"), browsing.all.map { it.id })
    val searching = assertIs<PickerList.Searching<HostModel>>(modelOptions(models, "mistral-7b").listFor("7"))
    assertEquals(listOf("llama-3-70b", "mistral-7b"), searching.matches.map { it.item.id })
  }
}
