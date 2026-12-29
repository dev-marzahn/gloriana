package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.GreetingCase
import dev.marzahn.gloriana.ui.components.DETAIL_HEADER_TAG
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.MetaText
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.library.CharacterPreview
import dev.marzahn.gloriana.ui.library.PreviewSheet
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.meta_creator
import dev.marzahn.gloriana.ui.resources.meta_creator_version
import dev.marzahn.gloriana.ui.resources.meta_dot_suffix
import dev.marzahn.gloriana.ui.resources.meta_version
import dev.marzahn.gloriana.ui.setup.CharacterStep
import dev.marzahn.gloriana.ui.setup.CharacterStepActions
import dev.marzahn.gloriana.ui.setup.FirstChatStep
import dev.marzahn.gloriana.ui.setup.NameEntry
import dev.marzahn.gloriana.ui.setup.OnlyCharactersGreeting
import dev.marzahn.gloriana.ui.setup.SetupCharacter
import dev.marzahn.gloriana.ui.setup.SetupCharacters
import dev.marzahn.gloriana.ui.setup.SetupFrameActions
import dev.marzahn.gloriana.ui.setup.SetupLibrary
import dev.marzahn.gloriana.ui.setup.SetupState
import dev.marzahn.gloriana.ui.setup.SetupStep
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertTrue

private const val SHORT_CREATOR = "Wren"
private const val SHORT_VERSION = "2.1"
private const val LONG_CREATOR =
  "https://example.com/creators/wren-storyteller/characters/tamsin-the-harbour-pilot/profile-page-link"
private const val LONG_VERSION =
  "2026.12.08-rev42-extended-lore-edition-with-alternate-openings-and-notes"
private const val LEAD_LONG_CREATOR = "lead-long-creator"
private const val TAIL_SHORT_VERSION = "tail-short-version"
private const val FULL_SHORT_VERSION = "full-short-version"
private const val LEAD_BOTH_LONG = "lead-both-long"
private const val TAIL_BOTH_LONG = "tail-both-long"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class CharacterMetaTest {
  private val phone = 400.dp

  private fun ComposeUiTest.show(width: Dp = phone, content: @Composable () -> Unit) {
    setContent {
      GlorianaTheme(widthClass = WidthClass.of(width)) {
        Box(Modifier.size(width, 900.dp)) { content() }
      }
    }
  }

  private fun longCharacterPage(): CharacterPageState.Shown = shownPage(
    character(
      fields = CharacterFields(
        name = "Tamsin",
        description = "Harbour pilot.",
        firstMessage = "Ahoy!",
        creator = LONG_CREATOR,
        characterVersion = SHORT_VERSION,
      ),
    ),
  )

  private fun setupState(step: SetupStep, character: SetupCharacter): SetupState.Shown = SetupState.Shown(
    step = step,
    library = SetupLibrary(
      connection = null,
      characters = SetupCharacters.One(character, OnlyCharactersGreeting.Read(GreetingCase.FirstOnly)),
      personaName = "Alex",
    ),
    imports = ImportState(),
    resumed = false,
    name = NameEntry("Alex"),
    picked = character.id,
  )

  @Test
  fun twoLineMetaRowSharesOneLineWhenBothFitAndBreaksAfterDotWhenLong() = runComposeUiTest {
    val singlePiece = getString(Res.string.meta_creator, SHORT_CREATOR)
    val shortMeta = getString(Res.string.meta_creator_version, SHORT_CREATOR, SHORT_VERSION)
    val longCreatorText = getString(Res.string.meta_creator, LONG_CREATOR)
    val dotText = getString(Res.string.meta_dot_suffix)
    val shortVersionText = getString(Res.string.meta_version, SHORT_VERSION)
    show {
      Column(Modifier.width(220.dp)) {
        CharacterMetaRow(SHORT_CREATOR, "")
        CharacterMetaRow(SHORT_CREATOR, SHORT_VERSION)
        val spacing = GlorianaTheme.spacing
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(spacing.s6),
          verticalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
          CharacterHeaderMeta(characterMeta(LONG_CREATOR, SHORT_VERSION))
        }
      }
    }
    val onePieceHeight = onNodeWithText(singlePiece).getBoundsInRoot().height
    val shortHeight = onNodeWithText(shortMeta).getBoundsInRoot().height
    assertTrue(
      shortHeight <= onePieceHeight + 1.dp && shortHeight >= onePieceHeight - 1.dp,
      "short row should share one line: $shortHeight vs $onePieceHeight",
    )

    val creatorBounds = onNodeWithText(longCreatorText).getBoundsInRoot()
    val dotBounds = onNodeWithText(dotText).getBoundsInRoot()
    val versionBounds = onNodeWithText(shortVersionText).getBoundsInRoot()
    assertTrue(creatorBounds.height <= onePieceHeight + 1.dp, "creator piece must clamp to 1 line")
    assertTrue(dotBounds.width > 0.dp, "separator must stay visible after a clamped creator")
    assertTrue(
      dotBounds.top >= creatorBounds.top - 1.dp && dotBounds.bottom <= creatorBounds.bottom + 1.dp,
      "separator must sit on line 1 beside the creator",
    )
    assertTrue(
      dotBounds.left >= creatorBounds.right - 1.dp,
      "separator must follow the creator on line 1",
    )
    assertTrue(
      versionBounds.top >= creatorBounds.bottom,
      "version must wrap onto line 2 after the separator",
    )
  }

  @Test
  fun twoLineMetaRowSinglePieceStaysOnOneLineAndBlankRendersNothing() = runComposeUiTest {
    val shortCreator = getString(Res.string.meta_creator, SHORT_CREATOR)
    val longCreator = getString(Res.string.meta_creator, LONG_CREATOR)
    val longVersion = getString(Res.string.meta_version, LONG_VERSION)
    show {
      Column(Modifier.width(220.dp)) {
        CharacterMetaRow(SHORT_CREATOR, "")
        CharacterMetaRow(LONG_CREATOR, "")
        CharacterMetaRow("", LONG_VERSION)
        CharacterMetaRow("   ", "")
      }
    }
    val oneLine = onNodeWithText(shortCreator).getBoundsInRoot().height
    assertTrue(onNodeWithText(longCreator).getBoundsInRoot().height <= oneLine + 1.dp)
    assertTrue(onNodeWithText(longVersion).getBoundsInRoot().height <= oneLine + 1.dp)
  }

  @Test
  fun oneLineSplitLayoutCutsCreatorFirstAndCapsVersionAtHalfTheLine() = runComposeUiTest {
    val lineWidth = 240.dp
    val longCreatorText = getString(Res.string.meta_creator, LONG_CREATOR)
    val shortVersionText = getString(Res.string.meta_version, SHORT_VERSION)
    val longVersionText = getString(Res.string.meta_version, LONG_VERSION)
    show {
      Column(Modifier.width(lineWidth)) {
        MetaText(shortVersionText, Modifier.testTag(FULL_SHORT_VERSION))
        SplitMetaLayout(
          lead = { MetaText(longCreatorText, Modifier.layoutId(SplitSlot.Lead).testTag(LEAD_LONG_CREATOR)) },
          tail = { MetaText(shortVersionText, Modifier.layoutId(SplitSlot.Tail).testTag(TAIL_SHORT_VERSION)) },
        )
        SplitMetaLayout(
          lead = { MetaText(longCreatorText, Modifier.layoutId(SplitSlot.Lead).testTag(LEAD_BOTH_LONG)) },
          tail = { MetaText(longVersionText, Modifier.layoutId(SplitSlot.Tail).testTag(TAIL_BOTH_LONG)) },
        )
      }
    }
    val fullShortVersionWidth = onNodeWithTag(FULL_SHORT_VERSION).getBoundsInRoot().width
    val leadLongBounds = onNodeWithTag(LEAD_LONG_CREATOR).getBoundsInRoot()
    val tailShortBounds = onNodeWithTag(TAIL_SHORT_VERSION).getBoundsInRoot()
    assertTrue(leadLongBounds.top == tailShortBounds.top, "long creator and short version must stay on one line")
    assertTrue(
      tailShortBounds.width >= fullShortVersionWidth - 1.dp,
      "short version must keep full width when creator is long: ${tailShortBounds.width} vs $fullShortVersionWidth",
    )
    assertTrue(leadLongBounds.width > 0.dp && leadLongBounds.right < tailShortBounds.left)

    val leadBothBounds = onNodeWithTag(LEAD_BOTH_LONG).getBoundsInRoot()
    val tailBothBounds = onNodeWithTag(TAIL_BOTH_LONG).getBoundsInRoot()
    assertTrue(leadBothBounds.top == tailBothBounds.top, "both long pieces must stay on one line")
    assertTrue(
      tailBothBounds.width <= lineWidth / 2 + 1.dp,
      "long version must take at most half the line: ${tailBothBounds.width} > ${lineWidth / 2}",
    )
    assertTrue(leadBothBounds.width > 0.dp && leadBothBounds.right < tailBothBounds.left)
  }

  @Test
  fun previewSheetBoundsLongMetaRowToTwoLines() = runComposeUiTest {
    val shortMeta = getString(Res.string.meta_creator_version, SHORT_CREATOR, SHORT_VERSION)
    val longMeta = getString(Res.string.meta_creator_version, LONG_CREATOR, SHORT_VERSION)
    show {
      Column {
        CharacterMetaRow(SHORT_CREATOR, SHORT_VERSION)
        PreviewSheet(
          preview = CharacterPreview(CharacterIds[0], "Tamsin", LONG_CREATOR, SHORT_VERSION, "Harbour pilot.", null),
          onOpen = {},
          onAvatar = {},
          onDismiss = {},
        )
      }
    }
    val oneLine = onNodeWithText(shortMeta).getBoundsInRoot().height
    val metaHeight = onNodeWithText(longMeta).assertIsDisplayed().getBoundsInRoot().height
    assertTwoLinesTall(metaHeight, oneLine, "PreviewSheet meta row")
  }

  private fun assertTwoLinesTall(height: Dp, oneLine: Dp, what: String) {
    assertTrue(height >= oneLine * 2 && height < oneLine * 3, "$what is $height tall, not two lines of $oneLine")
  }

  @Test
  fun characterHeaderBoundsLongMetaRowWhileFieldsKeepFullText() = runComposeUiTest {
    val shortMeta = getString(Res.string.meta_creator_version, SHORT_CREATOR, SHORT_VERSION)
    val longMeta = getString(Res.string.meta_creator_version, LONG_CREATOR, SHORT_VERSION)
    show {
      Column {
        CharacterMetaRow(SHORT_CREATOR, SHORT_VERSION)
        CharacterContent(longCharacterPage(), PageActions())
      }
    }
    val oneLine = onNodeWithText(shortMeta).getBoundsInRoot().height
    val headerMeta = onNode(hasText(longMeta) and hasAnyAncestor(hasTestTag(DETAIL_HEADER_TAG))).assertIsDisplayed()
    val headerMetaHeight = headerMeta.getBoundsInRoot().height
    assertTwoLinesTall(headerMetaHeight, oneLine, "Character header meta row")
    onNodeWithText(LONG_CREATOR).assertExists()
    onNodeWithText(SHORT_VERSION).assertExists()
  }

  @Composable
  private fun RowWithShortMeta() =
    ListRow("Ada", characterMetaLine(SHORT_CREATOR, SHORT_VERSION), onClick = null, avatar = {})

  @Test
  fun setupCharacterRowsBoundLongMetaRowToOneLine() = runComposeUiTest {
    val shortMeta = getString(Res.string.meta_creator_version, SHORT_CREATOR, SHORT_VERSION)
    val longMeta = getString(Res.string.meta_creator_version, LONG_CREATOR, SHORT_VERSION)
    val character = SetupCharacter(CharacterIds[0], "Tamsin", null, LONG_CREATOR, SHORT_VERSION)
    val frame = SetupFrameActions({}, {}, {})
    val stepActions = CharacterStepActions(FilePicker {}, {}, {})
    show {
      Column {
        RowWithShortMeta()
        CharacterStep(setupState(SetupStep.Character, character), {}, stepActions, frame)
      }
    }
    val oneLine = onNodeWithText(shortMeta).getBoundsInRoot().height
    val step3Bounds = onNodeWithText(longMeta).assertIsDisplayed().getBoundsInRoot()
    assertTrue(step3Bounds.height <= oneLine + 1.dp, "Setup step 3 meta row exceeded 1 line: ${step3Bounds.height}")
  }

  @Test
  fun setupFirstChatPanelBoundsLongMetaRowToOneLine() = runComposeUiTest {
    val shortMeta = getString(Res.string.meta_creator_version, SHORT_CREATOR, SHORT_VERSION)
    val longMeta = getString(Res.string.meta_creator_version, LONG_CREATOR, SHORT_VERSION)
    val character = SetupCharacter(CharacterIds[0], "Tamsin", null, LONG_CREATOR, SHORT_VERSION)
    val frame = SetupFrameActions({}, {}, {})
    show {
      Column {
        RowWithShortMeta()
        FirstChatStep(setupState(SetupStep.FirstChat, character), {}, {}, frame, {}, {})
      }
    }
    val oneLine = onNodeWithText(shortMeta).getBoundsInRoot().height
    val step5Bounds = onNodeWithText(longMeta).assertIsDisplayed().getBoundsInRoot()
    assertTrue(step5Bounds.height <= oneLine + 1.dp, "Setup step 5 meta row exceeded 1 line: ${step5Bounds.height}")
  }
}
