package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidation
import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.RegexTiming
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipSkipReason
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_regex_set
import dev.marzahn.gloriana.ui.resources.regex_max_depth
import dev.marzahn.gloriana.ui.resources.regex_min_depth
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.heldTyping
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val PHONE = 400.dp
private const val NAME_ERROR = "Give the replacement a name."
private const val FIND_ERROR = "Give it something to find."

private val skippedForEveryReason = listOf(
  SkippedRegexZipEntry("torn.json", RegexZipSkipReason.Damaged),
  SkippedRegexZipEntry("../escape.json", RegexZipSkipReason.Unsafe),
  SkippedRegexZipEntry("notes.txt", RegexZipSkipReason.NotARegexScript),
  SkippedRegexZipEntry("huge.json", RegexZipSkipReason.TooLarge),
  SkippedRegexZipEntry("maps/harbour.png", RegexZipSkipReason.NotARegexScript),
)

private val everyReasonsLine = listOf(
  "notes.txt, maps/harbour.png aren't SillyTavern regex scripts.",
  "huge.json is too large: a regex script can be at most 16 MB.",
  "../escape.json is unsafe: it would write files outside the import, or unpack to far more than its size.",
  "torn.json is damaged and can't be unpacked.",
)

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RegexSetScreensTest {
  @Test
  fun listShowsEmptyErrorAndPopulatedStatesAndCreateSheet() = runComposeUiTest {
    val setA = RegexSet(
      id = UuidV7IdFactory.newId(),
      name = "Status panels",
      scripts = listOf(
        RegexScript(
          id = UuidV7IdFactory.newId(),
          scriptName = "Panel",
          findRegex = "/<p>(.*)<\\/p>/g",
          replaceString = "<div>$1</div>",
          placement = listOf(RegexPlacement.AiOutput.code),
          markdownOnly = true,
        ),
      ),
    )
    var listing by mutableStateOf<Listing<ListedRegexSet>>(Listing.Loaded(emptyList(), null, emptyMap()))
    var importState by mutableStateOf(RegexSetImportState())
    var showCreate by mutableStateOf(false)
    var startedEmpty = false
    var importedZip = false

    setContent {
      TestShell(PHONE) {
        RegexSetsContent(
          listing = listing,
          importState = importState,
          actions = RegexSetsActions(onCreate = { showCreate = true }),
          shown = RowsShown(null, null),
          kindPicker = {},
        )
        if (showCreate) {
          CreateRegexSetSheet(
            onStartEmpty = { startedEmpty = true; showCreate = false },
            onImportZip = { importedZip = true; showCreate = false },
            onDismiss = { showCreate = false },
            importDisabled = false,
          )
        }
      }
    }

    onNodeWithText("No Regex sets yet").assertIsDisplayed()
    onAllNodesWithText("Add").onFirst().performClick()
    onNodeWithText("Start empty").assertIsDisplayed()
    onNodeWithText("Import a zip").assertIsDisplayed()
    onNodeWithText("Start empty").performClick()
    assertTrue(startedEmpty)

    showCreate = true
    onNodeWithText("Import a zip").performClick()
    assertTrue(importedZip)

    listing = Listing.CouldNotLoad
    onNode(hasText("Your Regex sets couldn't be loaded.", substring = true)).assertIsDisplayed()

    listing = Listing.Loaded(listOf(ListedRegexSet(setA, chatCount = 2)), null, emptyMap())
    importState = RegexSetImportState(
      failure = RegexImportFailureNote(1, "empty.zip", RegexImportFailureKind.NoValidScripts),
    )
    onNodeWithText("Status panels").assertIsDisplayed()
    onNodeWithText("1 replacement · in 2 chats").assertIsDisplayed()
    onNode(hasText("empty.zip wasn't imported: it holds no SillyTavern regex script.", substring = true))
      .assertIsDisplayed()
  }

  @Test
  fun setPageShowsInvalidFindIndicatorAndSkippedImportNote() = runComposeUiTest {
    val good = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Summary tag",
      findRegex = "/tag/g",
      replaceString = "",
      summarisationOnly = true,
    )
    val bad = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Broken regex",
      findRegex = "/[unclosed/g",
      replaceString = "",
      placement = listOf(RegexPlacement.AiOutput.code),
      markdownOnly = true,
    )
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "My set", scripts = listOf(good, bad))
    val state = RegexSetPageState.Shown(
      route = RegexSetRoute(set.id),
      stored = set,
      chatCount = 3,
      session = RegexSetSession(skippedImportFiles = skippedForEveryReason),
      invalidScriptIds = setOf(bad.id),
    )

    setContent {
      TestShell(PHONE) {
        RegexSetPageContent(state = state, actions = RegexSetPageActions())
      }
    }

    onAllNodesWithText("My set").onFirst().assertIsDisplayed()
    onNodeWithText("3 chats").performScrollTo().assertIsDisplayed()
    onNodeWithText("Summaries only").performScrollTo().assertIsDisplayed()
    onNodeWithText("Its Find can't run").performScrollTo().assertIsDisplayed()
    assertShownInOrder(listOf("5 files weren't imported:") + everyReasonsLine + "The rest were imported.")
  }

  @Test
  fun aZipWithNothingToImportNamesEachFileWithItsReason() = runComposeUiTest {
    val failure = RegexImportFailureNote(
      id = 1,
      fileName = "Harbour.zip",
      kind = RegexImportFailureKind.NoneImported(skippedForEveryReason),
    )
    setContent {
      TestShell(PHONE) {
        val noSets = Listing.Loaded(emptyList<ListedRegexSet>(), defaultId = null)
        RegexSetsContent(noSets, RegexSetImportState(failure = failure), RegexSetsActions(), RowsShown.None, {})
      }
    }

    assertShownInOrder(
      listOf("Harbour.zip wasn't imported: none of its files could be imported.") + everyReasonsLine +
        "Pick another file.",
    )
  }

  private fun ComposeUiTest.assertShownInOrder(lines: List<String>) {
    val tops = lines.map { onNodeWithText(it).assertExists().getUnclippedBoundsInRoot().top }
    assertEquals(tops.sorted().distinct(), tops)
    lines.forEach { onNodeWithText(it).performScrollTo().assertIsDisplayed() }
  }

  @Test
  fun timingPickerWarnsBeforePermanentTimingAndKeepLeavesCurrent() = runComposeUiTest {
    var chosen by mutableStateOf(RegexTiming.Display)
    var pickerOpen by mutableStateOf(true)

    setContent {
      TestShell(PHONE) {
        if (pickerOpen) {
          TimingPickerDialog(
            current = chosen,
            replacementName = "Strip OOC",
            onSelect = { chosen = it },
            onDismiss = { pickerOpen = false },
          )
        }
      }
    }

    val titleLeft = onNodeWithText("Timing").getUnclippedBoundsInRoot().left
    onNodeWithText("Keeps the saved chat").assertIsDisplayed()
    assertEquals(titleLeft, onNodeWithText("Keeps the saved chat").getUnclippedBoundsInRoot().left)
    onNodeWithText("Rewrites the saved chat").assertIsDisplayed()
    assertEquals(titleLeft, onNodeWithText("Rewrites the saved chat").getUnclippedBoundsInRoot().left)
    onNodeWithText("Receive").performClick()

    onNodeWithText("Rewrite saved messages?").assertIsDisplayed()
    onNodeWithText("Keep Display").performClick()
    assertEquals(RegexTiming.Display, chosen)
    assertTrue(pickerOpen)

    onNodeWithText("Receive and edit").performClick()
    onNodeWithText("Rewrite messages").performClick()
    assertEquals(RegexTiming.ReceiveAndEdit, chosen)
  }

  private fun ComposeUiTest.showReplacement(
    shown: RegexScript,
    scriptNow: RegexScript = shown,
    onIntent: (RegexSetIntent) -> Unit,
  ) {
    val opening = Opening.fresh(UuidV7IdFactory)
    val set = RegexSet(id = opening.id, name = "Formatting", scripts = listOf(shown))
    val session = RegexSetSession(unsaved = UnsavedCopy.of(set))
    val setPage = RegexSetPageState.Shown(NewRegexSetRoute(opening), null, 0, session)
    setContent {
      TestShell(PHONE) {
        RegexReplacementContent(
          page = ReplacementPage(setPage, shown),
          onLeave = {},
          onIntent = onIntent,
          scriptNow = { scriptNow },
          validateFind = { FindRegexValidation.Valid },
          onExport = {},
        )
      }
    }
  }

  @Test
  fun replacementPageValidatesFieldsBeforeSave() = runComposeUiTest {
    val sent = mutableListOf<RegexSetIntent>()
    showReplacement(blankRegexScript(UuidV7IdFactory.newId())) { sent += it }

    onNodeWithText("Save").performClick()
    onNodeWithText(NAME_ERROR).performScrollTo().assertIsDisplayed()
    onNodeWithText(FIND_ERROR).performScrollTo().assertIsDisplayed()
    assertEquals(emptyList(), sent)
  }

  @Test
  fun theDepthLabelsAreNotCutOnAPhone() = runComposeUiTest {
    showReplacement(blankRegexScript(UuidV7IdFactory.newId())) {}
    listOf(Res.string.regex_min_depth, Res.string.regex_max_depth).map { text(it) }.forEach { label ->
      assertFalse(textLayoutOf(label).isLineEllipsized(0), "\"$label\" is cut")
    }
  }

  @Test
  fun saveChecksTheReplacementAsLastEnteredAndNotAsShown() = runComposeUiTest {
    val shown = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "Stars", findRegex = "/a/g")
    val sent = mutableListOf<RegexSetIntent>()
    showReplacement(shown, scriptNow = shown.copy(scriptName = "")) { sent += it }

    onNodeWithText("Save").performClick()

    onNodeWithText(NAME_ERROR).performScrollTo().assertIsDisplayed()
    assertEquals(emptyList(), sent)
  }

  @Test
  fun typingInTwoFieldsInOneTurnClearsBothTheirErrors() = runComposeUiTest {
    showReplacement(blankRegexScript(UuidV7IdFactory.newId())) {}
    onNodeWithText("Save").performClick()
    waitForIdle()
    val typeName = heldTyping(SemanticsMatcher.expectValue(SemanticsProperties.Error, NAME_ERROR))
    val typeFind = heldTyping(SemanticsMatcher.expectValue(SemanticsProperties.Error, FIND_ERROR))

    runOnIdle {
      typeName("Stars")
      typeFind("/a/g")
    }

    waitForIdle()
    onAllNodesWithText(NAME_ERROR).assertCountEquals(0)
    onAllNodesWithText(FIND_ERROR).assertCountEquals(0)
  }

  @Test
  fun chatRegexPanelListsAttachedSetsAndMarksAlreadyAttachedInPicker() = runComposeUiTest {
    val setA = RegexSet(
      id = UuidV7IdFactory.newId(),
      name = "Status UI",
      scripts = listOf(blankRegexScript(UuidV7IdFactory.newId())),
    )
    val setB = RegexSet(id = UuidV7IdFactory.newId(), name = "Clean OOC", scripts = emptyList())
    var showPicker by mutableStateOf(false)
    var detached: RegexSet? = null
    var attachedPick: RegexSet? = null

    setContent {
      TestShell(PHONE) {
        Column {
          if (!showPicker) {
            ChatRegexSetsListContent(
              attached = listOf(setA),
              failure = ChatRegexChangeFailure(ChatRegexChange.Attach, "Broken set"),
              onBack = {},
              onAttach = { showPicker = true },
              onEdit = {},
              onDetach = { detached = it },
              onReorder = {},
            )
          } else {
            AttachRegexSetPickerContent(
              allSets = listOf(setA, setB),
              attachedIds = setOf(setA.id),
              chatTitle = "Tavern",
              onAttach = { attachedPick = it },
              onBack = { showPicker = false },
            )
          }
        }
      }
    }

    onNodeWithText("Status UI").assertIsDisplayed()
    onNode(hasText("Broken set wasn't attached.", substring = true)).assertIsDisplayed()
    onNodeWithContentDescription("Detach Status UI").performClick()
    assertEquals(setA, detached)

    onNodeWithText("Attach a Regex set").performClick()
    onNodeWithText("1 replacement · attached").assertIsDisplayed()
    onNodeWithText("Status UI").assertIsNotEnabled()
    onNodeWithText("Clean OOC").performClick()
    assertEquals(setB, attachedPick)
  }

  @Test
  fun regexSetsTitleButtonAndEmptyPrimaryReadAdd() = runComposeUiTest {
    var empty by mutableStateOf(false)
    setContent {
      TestShell(PHONE) {
        val listing = if (empty) Listing.Loaded(emptyList(), defaultId = null) else Listing.Loading
        RegexSetsContent(listing, RegexSetImportState(), RegexSetsActions(), RowsShown.None, {})
      }
    }

    onNode(hasContentDescription(text(Res.string.create_regex_set)) and hasClickAction())
      .assertIsDisplayed()
      .assert(hasUnheardCopy(text(Res.string.add)))
    onAllNodes(hasUnheardCopy(text(Res.string.create))).assertCountEquals(0)

    runOnIdle { empty = true }
    waitForIdle()
    onNode(hasText(text(Res.string.add)) and hasClickAction()).assertIsDisplayed()
    onAllNodes(hasText(text(Res.string.create))).assertCountEquals(0)
  }

  @Composable
  private fun TestShell(width: Dp, content: @Composable () -> Unit) {
    val navigator = rememberShellNavigator(Destination.Library)
    GlorianaTheme(widthClass = WidthClass.of(width)) {
      CompositionLocalProvider(LocalShellNavigator provides navigator) {
        Box(Modifier.size(width, 840.dp)) { content() }
      }
    }
  }
}
