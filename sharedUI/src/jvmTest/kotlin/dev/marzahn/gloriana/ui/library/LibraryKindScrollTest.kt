package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.awaitNode
import dev.marzahn.gloriana.ui.testing.importedCharacter
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

private const val ITEMS_PER_KIND = 24
private const val FIRST_SHOWN = 8
private const val AWAY_MILLIS = 8_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class LibraryKindScrollTest {
  private lateinit var navigator: ShellNavigator

  @Test
  fun eachLibraryKindIsWhereItWasLeftAfterALongLookAtTheOthers() = runComposeUiTest {
    LiveLibrary.use { library ->
      repeat(ITEMS_PER_KIND) { library.addOneOfEachKind(it) }
      showLibrary(library)
      val left = LibraryKind.entries.associateWith { kind ->
        show(kind)
        val atTheTop = rowPlaces(kind)
        onNode(hasScrollToIndexAction()).performScrollToIndex(FIRST_SHOWN)
        waitForIdle()
        rowPlaces(kind).also { assertNotEquals(atTheTop, it, "$kind didn't scroll") }
      }
      mainClock.advanceTimeBy(AWAY_MILLIS)

      for ((kind, places) in left) {
        show(kind)
        assertEquals(places, rowPlaces(kind), "$kind")
      }
    }
  }

  private suspend fun LiveLibrary.addOneOfEachKind(number: Int) {
    importedCharacter("${LibraryKind.Characters} $number")
    createdPersona("${LibraryKind.Personas} $number")
    createdPreset("${LibraryKind.Presets} $number")
    val lorebook = Lorebook(UuidV7IdFactory.newId(), "${LibraryKind.Lorebooks} $number", false, emptyList())
    assertIs<LorebookSaveResult.Saved>(koin.get<LorebookRepository>().create(lorebook, folderId = null))
    koin.get<RegexSetRepository>().save(RegexSet(UuidV7IdFactory.newId(), "${LibraryKind.RegexSets} $number"))
  }

  private fun ComposeUiTest.showLibrary(library: LiveLibrary) = setContent {
    library.Show {
      navigator = rememberShellNavigator(Destination.Library)
      Box(Modifier.size(411.dp, 800.dp)) {
        GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator)
      }
    }
  }

  private fun rowOf(kind: LibraryKind) = hasText("$kind ", substring = true)

  private fun ComposeUiTest.show(kind: LibraryKind) {
    runOnIdle { navigator.showLibraryKind(kind) }
    awaitNode(rowOf(kind))
    waitForIdle()
  }

  private fun ComposeUiTest.rowPlaces(kind: LibraryKind): Map<String, Float> =
    onAllNodes(rowOf(kind)).fetchSemanticsNodes()
      .filter { it.layoutInfo.isPlaced }
      .associate { it.config[SemanticsProperties.Text].joinToString() to it.positionInRoot.y }
}
