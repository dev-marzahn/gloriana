package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_greeting
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate_spoken
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tap
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
internal fun ComposeUiTest.showApp(library: LiveLibrary) {
  setContent {
    library.Show {
      Box(Modifier.size(1000.dp, 760.dp)) {
        val navigator = rememberShellNavigator(Destination.Library)
        GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
      }
    }
  }
}

@OptIn(ExperimentalTestApi::class)
internal suspend fun ComposeUiTest.openCharacter(library: LiveLibrary, name: String) {
  showApp(library)
  tap(tile(name))
  waitFor(saveButton())
}

@OptIn(ExperimentalTestApi::class)
internal suspend fun ComposeUiTest.openPersona(library: LiveLibrary, name: String) {
  showApp(library)
  tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())
  tap(tile(name))
  waitFor(saveButton())
}

internal fun tile(name: String) = hasText(name) and hasClickAction() and !hasSetTextAction()

internal fun nameField(name: String) = hasText(name) and hasSetTextAction()

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
  waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitForNo(matcher: SemanticsMatcher) {
  waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tapPinned(matcher: SemanticsMatcher) {
  waitFor(matcher)
  onAllNodes(matcher).onFirst().performClick()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tapOnPage(matcher: SemanticsMatcher) {
  waitFor(matcher)
  onAllNodes(matcher).onFirst().performScrollTo().performClick()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.type(field: SemanticsMatcher, text: String) {
  waitFor(field)
  onNode(field).performTextReplacement(text)
}

internal suspend fun saveButton() = hasText(getString(Res.string.save)) and hasClickAction()

@OptIn(ExperimentalTestApi::class)
internal suspend fun ComposeUiTest.showAlternateGreetings(count: Int) {
  val firstGreeting = hasText(getString(Res.string.field_optional, getString(Res.string.field_greeting)))
  waitFor(firstGreeting)
  onNode(firstGreeting).performScrollTo()
  tap(hasContentDescription(getString(Res.string.greetings_tab_alternate_spoken, count)))
}

internal suspend fun LiveLibrary.stored(id: Uuid): Character {
  val stored = koin.get<CharacterRepository>().storedCharacter(id).first()
  return assertIs<StoredCharacter.Readable>(stored).character
}
