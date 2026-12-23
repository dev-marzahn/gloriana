package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookSession
import dev.marzahn.gloriana.ui.lorebooks.entryRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LorebookEntryCharacterTagsTest {
  private fun LiveLibrary.saveLorebook(filter: CharacterFilter = CharacterFilter()): Lorebook = runBlocking {
    val lorebook = Lorebook(
      id = UuidV7IdFactory.newId(),
      name = "Harbour",
      global = false,
      entries = listOf(
        LorebookEntry(
          id = UuidV7IdFactory.newId(),
          fields = LorebookEntryFields(
            keys = listOf("anchor"),
            comment = "Docks",
            content = "The harbour smells of tar.",
            characterFilter = filter,
          ),
        ),
      ),
    )
    assertIs<LorebookSaveResult.Saved>(koin.get<LorebookRepository>().create(lorebook, folderId = null))
    lorebook
  }

  private fun ComposeUiTest.openEntryMoreSettings(
    library: LiveLibrary,
    lorebook: Lorebook,
    onColors: (subtle: Color, muted: Color) -> Unit = { _, _ -> },
  ) {
    val pageStore = object : ViewModelStoreOwner {
      override val viewModelStore = ViewModelStore()
    }
    setContent {
      library.Show {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalViewModelStoreOwner provides pageStore,
        ) {
          Box(Modifier.size(400.dp, 700.dp)) {
            GlorianaTheme(WidthClass.of(400.dp)) {
              onColors(GlorianaTheme.colors.textSubtle, GlorianaTheme.colors.textMuted)
              WithoutSystemBars {
                LorebookEntryScreen(LorebookRoute(lorebook.id).entryRoute(lorebook.entries.single().id))
              }
            }
          }
        }
      }
    }
    waitFor(hasText("More settings"))
    onAllNodes(hasText("More settings") and hasClickAction()).onFirst()
      .performScrollTo()
      .performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()
  }

  private fun ComposeUiTest.textColorOf(label: String): Color {
    val node = onAllNodes(hasText(label)).onFirst().fetchSemanticsNode()
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    return results.single().layoutInput.style.color
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun hintReflectsIncludeAndExcludeModes() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.saveLorebook()
      openEntryMoreSettings(library, lorebook)

      waitFor(hasText("Sent only in chats with Characters carrying one of these Tags."))
      onAllNodes(hasText("Leave them out instead") and isToggleable()).onFirst()
        .performScrollTo()
        .performSemanticsAction(SemanticsActions.OnClick)
      waitForIdle()

      onAllNodes(hasText("Sent in every chat but theirs.")).assertCountEquals(2)
    }
  }

  @Test
  fun addsOnlyExistingLibraryTagsAndRejectsUnknownTypedName() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking {
        val mara = library.importedCharacter("Mara")
        library.koin.get<TagRepository>().replaceTagNames(LibraryItemKind.Character, mara, listOf("Fantasy"))
      }
      val lorebook = library.saveLorebook()
      var mutedColor = Color.Unspecified
      openEntryMoreSettings(library, lorebook) { _, muted -> mutedColor = muted }

      val tagInput = hasSetTextAction() and hasText("Add a tag")
      waitFor(tagInput)
      onAllNodes(tagInput).onFirst().performScrollTo().performTextReplacement("zzzq")
      waitForIdle()
      onAllNodes(hasText("Add \"zzzq\" as a new Tag")).assertCountEquals(0)
      onAllNodes(hasSetTextAction() and hasText("zzzq")).onFirst().performImeAction()
      waitForIdle()
      onAllNodes(hasContentDescription("Remove zzzq")).assertCountEquals(0)

      onAllNodes(hasSetTextAction() and hasText("zzzq")).onFirst().performTextReplacement("fantasy")
      onAllNodes(hasSetTextAction() and hasText("fantasy")).onFirst().performImeAction()
      waitForIdle()
      waitFor(hasContentDescription("Remove Fantasy"))
      assertEquals(mutedColor, textColorOf("Fantasy"))
    }
  }

  @Test
  fun importedUnknownTagShowsNotATagNoteAndNothingMatchesHint() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.saveLorebook(
        filter = CharacterFilter(tags = listOf("ImportedTag"), exclude = false),
      )
      var subtleColor = Color.Unspecified
      var mutedColor = Color.Unspecified
      openEntryMoreSettings(library, lorebook) { subtle, muted ->
        subtleColor = subtle
        mutedColor = muted
      }

      waitFor(hasContentDescription("Remove ImportedTag"))
      waitFor(hasText("Not a Tag in your library"))
      waitFor(hasText("Nothing here matches, so this entry isn't sent. Edit the filter."))
      assertNotEquals(mutedColor, subtleColor)
      assertEquals(subtleColor, textColorOf("ImportedTag"))

      onAllNodes(hasText("Leave them out instead") and isToggleable()).onFirst()
        .performScrollTo()
        .performSemanticsAction(SemanticsActions.OnClick)
      waitForIdle()

      waitFor(hasText("Not a Tag in your library"))
      waitForNone(hasText("Nothing here matches, so this entry isn't sent. Edit the filter."))
    }
  }

  @Test
  fun emptiedCharacterFilterShowsNothingMatchesHint() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.saveLorebook(
        filter = CharacterFilter(emptied = true),
      )
      openEntryMoreSettings(library, lorebook)

      waitFor(hasText("Nothing here matches, so this entry isn't sent. Edit the filter."))
      onAllNodes(hasText("Not a Tag in your library")).assertCountEquals(0)
    }
  }

  @Test
  fun loadingKnownTagsHidesUnknownTagNoteSubtleStylingAndNothingMatchesHint() = runComposeUiTest {
    val entry = LorebookEntry(
      id = UuidV7IdFactory.newId(),
      fields = LorebookEntryFields(
        keys = listOf("anchor"),
        comment = "Docks",
        content = "The harbour smells of tar.",
        characterFilter = CharacterFilter(tags = listOf("Fantasy"), exclude = false),
      ),
    )
    val lorebook = Lorebook(
      id = UuidV7IdFactory.newId(),
      name = "Harbour",
      global = false,
      entries = listOf(entry),
    )
    val page = EntryPage(
      lorebookPage = LorebookPageState.Shown(
        route = LorebookRoute(lorebook.id),
        stored = lorebook,
        places = LorebookPlaces.Nowhere,
        session = LorebookSession(),
      ),
      entry = entry,
    )
    var mutedColor = Color.Unspecified
    setContent {
      Box(Modifier.size(400.dp, 700.dp)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          mutedColor = GlorianaTheme.colors.textMuted
          WithoutSystemBars {
            LorebookEntryContent(
              page = page,
              actions = EntryPageActions(knownTags = KnownTags.Loading),
              entryNow = { entry },
            )
          }
        }
      }
    }
    waitFor(hasText("More settings"))
    onAllNodes(hasText("More settings") and hasClickAction()).onFirst()
      .performScrollTo()
      .performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()

    waitFor(hasContentDescription("Remove Fantasy"))
    assertEquals(mutedColor, textColorOf("Fantasy"))
    onAllNodes(hasText("Not a Tag in your library")).assertCountEquals(0)
    onAllNodes(hasText("Nothing here matches, so this entry isn't sent. Edit the filter.")).assertCountEquals(0)
  }
}
