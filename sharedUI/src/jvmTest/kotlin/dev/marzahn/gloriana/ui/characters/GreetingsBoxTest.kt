package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add_alternate_greeting
import dev.marzahn.gloriana.ui.resources.add_group_greeting
import dev.marzahn.gloriana.ui.resources.field_alternate_greeting
import dev.marzahn.gloriana.ui.resources.greeting_next
import dev.marzahn.gloriana.ui.resources.greeting_previous
import dev.marzahn.gloriana.ui.resources.greeting_removed
import dev.marzahn.gloriana.ui.resources.greeting_search
import dev.marzahn.gloriana.ui.resources.greetings_alternate_all
import dev.marzahn.gloriana.ui.resources.greetings_alternate_position
import dev.marzahn.gloriana.ui.resources.greetings_alternate_title
import dev.marzahn.gloriana.ui.resources.greetings_empty_greeting
import dev.marzahn.gloriana.ui.resources.greetings_group_none
import dev.marzahn.gloriana.ui.resources.greetings_move_alternate_earlier
import dev.marzahn.gloriana.ui.resources.greetings_move_alternate_later
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate_spoken
import dev.marzahn.gloriana.ui.resources.greetings_tab_first
import dev.marzahn.gloriana.ui.resources.greetings_tab_group
import dev.marzahn.gloriana.ui.resources.greetings_tab_group_spoken
import dev.marzahn.gloriana.ui.resources.remove_alternate_greeting
import dev.marzahn.gloriana.ui.resources.reorder_moved
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val NarrowPhone = 300.dp
private const val LARGE_TEXT = 2f

private class EditedCopy(draft: CharacterDraft) {
  private var unsaved by mutableStateOf(unsavedCopyOf(CharacterCopy.of(draft)))
  val copy: CharacterCopy get() = unsaved.draft
  var holding = false
  private val held = mutableListOf<CharacterEdit>()

  fun edit(edit: CharacterEdit) {
    if (holding) held += edit else unsaved = unsaved.edited(edit)
  }

  fun add(list: GreetingList): Int {
    val key = held.fold(copy) { copy, edit -> edit.applied(copy) }.newGreetingKey
    edit(CharacterEdit.AddGreeting(list, key))
    return key
  }

  fun deliver() {
    holding = false
    unsaved = unsaved.withEdits(held)
    held.clear()
  }

  fun save() {
    val saving = unsaved.savingStarted()
    val written = saving.draft.withSaved(requireNotNull(saving.draft.toSaved()))
    unsaved = saving.saved(written)
  }

  fun discard() {
    unsaved = unsaved.discarded()
  }

  fun texts(list: GreetingList) = copy.greetings(list).map(Greeting::text)
}

private fun cardWith(alternates: List<String>, group: List<String> = emptyList()) = CharacterDraft(
  CharacterFields(
    name = "Ada",
    firstMessage = "Hello there",
    alternateGreetings = alternates,
    groupOnlyGreetings = group,
  ),
)

private fun alternate(number: Int) = hasContentDescription(text(Res.string.field_alternate_greeting, number))

private fun position(number: Int, of: Int) = hasText(text(Res.string.greetings_alternate_position, number, of))

private fun said(text: String) =
  SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and hasContentDescription(text)

private fun alternatesTab(count: Int) = hasContentDescription(text(Res.string.greetings_tab_alternate_spoken, count))

private fun groupTab(count: Int) = hasContentDescription(text(Res.string.greetings_tab_group_spoken, count))

private val addAlternateButton = hasContentDescription(text(Res.string.add_alternate_greeting)) and hasClickAction()

private val next = hasContentDescription(text(Res.string.greeting_next))

private val previous = hasContentDescription(text(Res.string.greeting_previous))

private fun searchField(count: Int) =
  hasSetTextAction() and hasText(runBlocking { getPluralString(Res.plurals.greeting_search, count, count) })

private fun pickerRow(number: Int) =
  hasText(text(Res.string.field_alternate_greeting, number)) and hasClickAction()

private val editedField = isFocused() and hasSetTextAction()

@Composable
private fun BoxOnPage(edited: EditedCopy, width: Dp = 400.dp) {
  GlorianaTheme(WidthClass.of(width)) {
    CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
      Column(Modifier.width(width).verticalScroll(rememberScrollState())) {
        GreetingsBox(edited.copy, enabled = true, onEdit = edited::edit, onAdd = edited::add)
      }
    }
  }
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.showAlternates(edited: EditedCopy) {
  setContent { BoxOnPage(edited) }
  tap(alternatesTab(edited.copy.greetings(GreetingList.Alternate).size))
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
  onNode(matcher).performClick()
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.typeInto(field: SemanticsMatcher, value: String) {
  onNode(field).performClick()
  onNode(editedField).performTextReplacement(value)
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.fitsOnOneLine(label: String): Boolean {
  val layout = textLayoutOf(label)
  return layout.getLineEnd(0, visibleEnd = true) == label.length && layout.getLineRight(0) <= layout.size.width
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.shows(matcher: SemanticsMatcher) {
  onNode(matcher).assertExists()
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.showsNo(matcher: SemanticsMatcher) {
  onNode(matcher).assertDoesNotExist()
}

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GreetingsBoxTest {
  @Test
  fun alternatesShowOneAtATimeAndEditsSurviveSwitchingListsAndSteps() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi", "Howdy"), group = listOf("Hello, all")))
    showAlternates(edited)
    shows(position(1, 3))
    showsNo(hasText("Hi"))

    tap(next)
    typeInto(alternate(2), "Hi, edited")
    tap(groupTab(1))
    shows(hasText("Hello, all"))
    tap(hasText(text(Res.string.greetings_tab_first)) and hasClickAction())
    shows(hasText("Hello there"))
    tap(alternatesTab(3))

    shows(position(2, 3))
    shows(alternate(2) and hasText("Hi, edited"))
    assertEquals(listOf("Ahoy", "Hi, edited", "Howdy"), edited.texts(GreetingList.Alternate))
  }

  @Test
  fun steppingToAnEndFocusesTheOtherStep() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi")))
    showAlternates(edited)

    tap(next)
    shows(previous and isFocused())
    tap(previous)
    shows(next and isFocused())
  }

  @Test
  fun movingKeepsTheGreetingShownAndSaysWhereItWentThenDiscardPutsTheOrderBack() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi", "Howdy")))
    showAlternates(edited)
    tap(next)
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 2)))

    shows(position(1, 3))
    shows(alternate(1) and hasText("Hi"))
    shows(said(text(Res.string.reorder_moved, text(Res.string.field_alternate_greeting, 2), 1, 3)))
    shows(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 1)) and isNotEnabled())
    shows(hasContentDescription(text(Res.string.greetings_move_alternate_later, 1)) and isFocused())
    assertEquals(listOf("Hi", "Ahoy", "Howdy"), edited.texts(GreetingList.Alternate))

    edited.discard()
    shows(position(2, 3))
    shows(alternate(2) and hasText("Hi"))
  }

  @Test
  fun movingAGreetingPastOneWithTheSameTextFollowsTheMovedOne() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Hi", "Hi")))
    showAlternates(edited)
    tap(next)
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 2)))

    shows(position(1, 2))
    shows(said(text(Res.string.reorder_moved, text(Res.string.field_alternate_greeting, 2), 1, 2)))
  }

  @Test
  fun removeShowsTheNextElseThePreviousElseTheEmptyList() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi", "Howdy")))
    showAlternates(edited)
    tap(next)
    tap(hasContentDescription(text(Res.string.remove_alternate_greeting, 2)))

    shows(position(2, 2))
    shows(alternate(2) and hasText("Howdy"))
    shows(said(text(Res.string.greeting_removed, text(Res.string.field_alternate_greeting, 2))))

    tap(hasContentDescription(text(Res.string.remove_alternate_greeting, 2)))
    shows(position(1, 1))
    shows(alternate(1) and hasText("Ahoy"))

    tap(hasContentDescription(text(Res.string.remove_alternate_greeting, 1)))
    shows(hasText(text(Res.string.add_alternate_greeting)) and isFocused())
    assertEquals(emptyList(), edited.texts(GreetingList.Alternate))
  }

  @Test
  fun addAppendsABlankGreetingShowsItAndFocusesItsField() = runComposeUiTest {
    val edited = EditedCopy(cardWith(emptyList()))
    showAlternates(edited)
    tap(hasText(text(Res.string.add_alternate_greeting)) and hasClickAction())

    shows(position(1, 1))
    typeInto(editedField, "Ahoy")
    tap(addAlternateButton)
    shows(position(2, 2))
    assertEquals(listOf("Ahoy", ""), edited.texts(GreetingList.Alternate))
  }

  @Test
  fun anAddThePageDeliversLateStillShowsAndFocusesTheNewGreeting() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy")))
    showAlternates(edited)
    edited.holding = true
    tap(addAlternateButton)
    waitForIdle()
    shows(position(1, 1))

    edited.deliver()

    shows(position(2, 2))
    shows(editedField)
  }

  @Test
  fun aRemovalStillPendingWhenTheTabChangesFocusesNothingInTheOtherList() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy")))
    showAlternates(edited)
    edited.holding = true
    tap(hasContentDescription(text(Res.string.remove_alternate_greeting, 1)))
    waitForIdle()
    tap(groupTab(0))

    edited.deliver()

    shows(hasText(text(Res.string.add_group_greeting)))
    showsNo(isFocused() and hasText(text(Res.string.add_group_greeting)))
  }

  @Test
  fun afterSaveTheSameGreetingStaysShownAsTheListRenumbers() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi", "Howdy")))
    showAlternates(edited)
    tap(next)
    tap(next)
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 3)))
    shows(position(2, 3))

    edited.save()

    shows(position(2, 3))
    shows(alternate(2) and hasText("Howdy"))
  }

  @Test
  fun aSaveThatStoresTheSameGreetingsStillKeepsTheShownOne() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi")))
    showAlternates(edited)
    tap(next)
    tap(hasContentDescription(text(Res.string.remove_alternate_greeting, 2)))
    tap(addAlternateButton)
    typeInto(editedField, "Hi")
    tap(addAlternateButton)
    tap(previous)
    shows(position(2, 3))

    edited.save()

    assertEquals(listOf("Ahoy", "Hi"), edited.copy.basis.fields.alternateGreetings)
    shows(position(2, 2))
    shows(alternate(2) and hasText("Hi"))
  }

  @Test
  fun aBlankGreetingSaveDropsGivesWayToTheNearestOneBeforeIt() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi")))
    showAlternates(edited)
    tap(addAlternateButton)
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 3)))
    shows(position(2, 3))

    edited.save()

    shows(position(1, 2))
    shows(alternate(1) and hasText("Ahoy"))
  }

  @Test
  fun aBlankFirstGreetingSaveDropsGivesWayToTheOneAfterIt() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "Hi")))
    showAlternates(edited)
    tap(addAlternateButton)
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 3)))
    tap(hasContentDescription(text(Res.string.greetings_move_alternate_earlier, 2)))
    shows(position(1, 3))

    edited.save()

    shows(position(1, 2))
    shows(alternate(1) and hasText("Ahoy"))
  }

  @Test
  fun thePickerListsEveryGreetingInOrderAndJumpsToThePickedOne() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy", "", "Howdy")))
    showAlternates(edited)
    tap(position(1, 3))

    shows(hasText(text(Res.string.greetings_alternate_title)))
    shows(hasText(text(Res.string.greetings_alternate_all, 3)))
    shows(pickerRow(1) and isSelected())
    shows(hasText(text(Res.string.greetings_empty_greeting)))
    shows(hasText("Howdy"))
    tap(pickerRow(3))

    showsNo(hasText(text(Res.string.greetings_alternate_title)))
    shows(position(3, 3))
    shows(alternate(3) and hasText("Howdy"))
  }

  @Test
  fun aPickerRowPreviewsOnlyTheFirstLineButSearchFindsTheRest() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Hi", "Ahoy there\nSecond line here")))
    showAlternates(edited)
    tap(position(1, 2))

    shows(hasText("Ahoy there"))
    showsNo(hasText("Second line", substring = true))

    typeInto(searchField(2), "Second")

    shows(pickerRow(2) and hasText("Ahoy there Second line here"))
  }

  @Test
  fun aNarrowPhoneWithLargeTextScrollsTheTabsRatherThanCuttingTheirLabels() =
    runSkikoComposeUiTest(Size(NarrowPhone.value, 200f), Density(1f, fontScale = LARGE_TEXT)) {
      val edited = EditedCopy(cardWith(List(123) { "Hi $it" }, group = List(45) { "Hello $it" }))
      setContent { BoxOnPage(edited, NarrowPhone) }
      waitForIdle()

      val tabs = with(Res.string) { listOf(greetings_tab_first, greetings_tab_alternate, greetings_tab_group) }
      (tabs.map { text(it) } + listOf("123", "45")).forEach { label ->
        assertTrue(fitsOnOneLine(label), "\"$label\" is cut")
      }
      val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        .fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
      assertTrue(assertNotNull(track).maxValue() > 0f)
    }

  @Test
  fun theShownTabAndGreetingsOutliveARecreatedPage() {
    val copy = CharacterCopy.of(cardWith(listOf("Ahoy", "Hi"), group = listOf("Hello, all")))
    val shown = ShownGreetings(GreetingsTab.Alternate, mapOf(GreetingList.Alternate to 1))

    val saved = with(ShownGreetings.Saver) { SaverScope { true }.save(shown) }
    val restored = ShownGreetings.Saver.restore(requireNotNull(saved))

    assertEquals(GreetingsTab.Alternate, restored?.tab)
    assertEquals(1, restored?.shownIn(copy, GreetingList.Alternate))
    assertEquals(0, restored?.shownIn(copy, GreetingList.Group))
  }

  @Test
  fun anEmptyGroupListOffersOnlyToAdd() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy")))
    setContent { BoxOnPage(edited) }
    tap(groupTab(0))

    shows(hasText(text(Res.string.greetings_group_none)))
    showsNo(next)
  }

  @Test
  fun editRowAddButtonFillsRemainingRowWidth() = runComposeUiTest {
    val edited = EditedCopy(cardWith(listOf("Ahoy")))
    showAlternates(edited)

    val removeBounds = onNode(hasContentDescription(text(Res.string.remove_alternate_greeting, 1))).getBoundsInRoot()
    val addBounds = onNode(hasContentDescription(text(Res.string.add_alternate_greeting))).getBoundsInRoot()
    assertTrue(
      addBounds.left - removeBounds.right <= 12.dp,
      "Expected AddRow to fill remaining row width after remove button, gap was ${addBounds.left - removeBounds.right}",
    )
  }
}
