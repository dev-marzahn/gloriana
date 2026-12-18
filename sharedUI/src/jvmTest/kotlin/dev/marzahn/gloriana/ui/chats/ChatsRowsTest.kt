package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.library.LibraryRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.settings.SettingsRoute
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TIME = "9:41"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatsRowsTest {
  private val times = ChatTimes(
    object : LocalTimeFormats {
      override fun utcOffsetSeconds(at: Instant) = 0

      override fun time(at: Instant) = TIME

      override fun weekday(at: Instant) = TIME

      override fun shortDate(at: Instant) = TIME

      override fun longDate(at: Instant) = TIME
    },
    Clock.System,
  )

  private fun row(title: String, excerpt: ChatRowExcerpt, status: ChatRowStatus? = null) = ChatRow(
    id = Uuid.random(),
    title = title,
    picture = ChatRowPicture.CharacterDeleted,
    excerpt = excerpt,
    status = status,
    activeAt = Clock.System.now(),
  )

  private fun ComposeUiTest.showState(state: ChatsState, width: Dp = 400.dp) {
    setContent {
      Box(Modifier.size(width, 900.dp)) {
        GlorianaApp(
          entryProvider<NavKey> {
            entry<ChatsRoute> {
              ChatsContent(state, ChatsActions({}, {}, {}, {}, {}, {}, {}), null, times)
            }
            entry<LibraryRoute> { }
            entry<SettingsRoute> { }
          },
          navigator = rememberShellNavigator(Destination.Chats),
          escapeKey = EscapeKey(),
        )
      }
    }
  }

  private fun ComposeUiTest.showRows(vararg rows: ChatRow) = showState(ChatsState.Loaded(rows.toList()))

  private fun said(text: String, byUser: Boolean) = ChatRowExcerpt.Said(listOf(ExcerptPart.Words(text)), byUser)

  @Test
  fun eachImageInTheExcerptReadsImage() = runComposeUiTest {
    val parts = listOf(ExcerptPart.Words("Look"), ExcerptPart.Image, ExcerptPart.Words("here"))
    showRows(row("Wren", ChatRowExcerpt.Said(parts, byUser = false)))

    onAllNodesWithText("Look Image here", useUnmergedTree = true).assertCountEquals(1)
  }

  @Test
  fun theUsersMessageReadsYouAndTheCharactersReadsAsItIs() = runComposeUiTest {
    showRows(
      row("Wren", said("Shall we go?", byUser = true)),
      row("Wren at sea", said("The tide is turning.", byUser = false)),
    )

    onAllNodesWithText("You: Shall we go?", useUnmergedTree = true).assertCountEquals(1)
    onAllNodesWithText("The tide is turning.", useUnmergedTree = true).assertCountEquals(1)
    onAllNodesWithText("You: The tide is turning.", useUnmergedTree = true).assertCountEquals(0)
  }

  @Test
  fun aChatWithNoMessagesReadsNoMessagesYet() = runComposeUiTest {
    showRows(row("Wren", ChatRowExcerpt.NoMessages))

    onAllNodesWithText("No messages yet", useUnmergedTree = true).assertCountEquals(1)
  }

  @Test
  fun aDraftReadsDraftInAccentTextThenTheDraftInMutedText() = runComposeUiTest {
    val parts = listOf(ExcerptPart.Words("Look"), ExcerptPart.Image)
    showRows(row("Wren", ChatRowExcerpt.Draft(parts), ChatRowStatus.Failed))

    val line = onNodeWithText("Draft: Look Image", useUnmergedTree = true).fetchSemanticsNode()
      .config[SemanticsProperties.Text].single()
    val draftStart = "Draft: ".length
    assertEquals(LightLookColors.accentText, line.colorAt(0))
    assertEquals(LightLookColors.accentText, line.colorAt(draftStart - 1))
    assertEquals(LightLookColors.textMuted, line.colorAt(draftStart))
    assertEquals(LightLookColors.textMuted, line.colorAt(line.length - 1))
    onAllNodesWithText("The reply failed", useUnmergedTree = true).assertCountEquals(1)
  }

  @Test
  fun aScreenReaderReadsTheDraftAsWritten() = runComposeUiTest {
    showRows(row("Wren", ChatRowExcerpt.Draft(listOf(ExcerptPart.Words("Shall we go?")))))

    val read = onNode(hasClickAction() and hasText("Wren")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    assertEquals(listOf("Wren", "Draft: Shall we go?", TIME), read)
  }

  private fun AnnotatedString.colorAt(index: Int): Color? =
    spanStyles.filter { index in it.start until it.end }.lastOrNull { it.item.color.isSpecified }?.item?.color

  @Test
  fun eachStatusIsAThirdLineUnderTheExcerpt() = runComposeUiTest {
    val statuses = mapOf(
      ChatRowStatus.Writing to "Writing a reply…",
      ChatRowStatus.Failed to "The reply failed",
      ChatRowStatus.NoConnection to "No Connection set",
      ChatRowStatus.Unfinished to "Unfinished reply",
    )
    showRows(
      *statuses.keys.map { row("Wren ${it.name}", said("About ${it.name}", byUser = false), it) }
        .toTypedArray(),
    )

    statuses.forEach { (status, text) ->
      val excerpt = onNodeWithText("About ${status.name}", useUnmergedTree = true).getUnclippedBoundsInRoot()
      val line = onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertTrue(excerpt.bottom <= line.top, "$text sits under the excerpt")
    }
  }

  @Test
  fun aScreenReaderReadsTheTitleTheExcerptTheStatusAndTheTime() = runComposeUiTest {
    showRows(row("Wren", said("Shall we go?", byUser = true), ChatRowStatus.Failed))

    val read = onNode(hasClickAction() and hasText("Wren")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    assertEquals(listOf("Wren", "You: Shall we go?", "The reply failed", TIME), read)
  }

  @Test
  fun loadedChatsShowsCreateWithoutAnAddRowOnCompactAndExpanded() {
    listOf(400.dp, 900.dp).forEach { width ->
      runComposeUiTest {
        showState(ChatsState.Loaded(listOf(row("Wren", ChatRowExcerpt.NoMessages))), width = width)
        onNodeWithContentDescription("Start a new chat").assert(hasUnheardCopy("Create"))
        onAllNodesWithText("Start a new chat").assertCountEquals(0)
      }
    }
  }

  @Test
  fun emptyChatsShowsPickACharacterAndHidesCreateAndAddRow() = runComposeUiTest {
    showState(ChatsState.Loaded(emptyList()))
    onAllNodesWithText("Pick a Character").assertCountEquals(1)
    onAllNodesWithContentDescription("Start a new chat").assertCountEquals(0)
    onAllNodes(hasUnheardCopy("Create")).assertCountEquals(0)
    onAllNodesWithText("Start a new chat").assertCountEquals(0)
  }

  @Test
  fun loadingAndErrorStatesShowCreateWithoutAnAddRow() {
    listOf(ChatsState.Loading, ChatsState.CouldNotLoad).forEach { state ->
      runComposeUiTest {
        showState(state)
        onNodeWithContentDescription("Start a new chat").assert(hasUnheardCopy("Create"))
        onAllNodesWithText("Start a new chat").assertCountEquals(0)
      }
    }
  }
}
