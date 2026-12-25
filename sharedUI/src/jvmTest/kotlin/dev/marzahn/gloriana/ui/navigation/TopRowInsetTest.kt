package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.CharacterContent
import dev.marzahn.gloriana.ui.characters.PageActions
import dev.marzahn.gloriana.ui.characters.newPage
import dev.marzahn.gloriana.ui.chats.ChatHeader
import dev.marzahn.gloriana.ui.chats.ChatPageState
import dev.marzahn.gloriana.ui.chats.GreetingReader
import dev.marzahn.gloriana.ui.chats.HeaderActions
import dev.marzahn.gloriana.ui.chats.HeaderPanel
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DETAIL_HEADER_TAG
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.connections.KeysGate
import dev.marzahn.gloriana.ui.connections.UnlockContent
import dev.marzahn.gloriana.ui.connections.UnlockEntry
import dev.marzahn.gloriana.ui.janitor.JANITOR_TOP_BAR_TAG
import dev.marzahn.gloriana.ui.janitor.JanitorBrowseHeader
import dev.marzahn.gloriana.ui.janitor.JanitorBrowseState
import dev.marzahn.gloriana.ui.janitor.JanitorHeaderSearch
import dev.marzahn.gloriana.ui.janitor.JanitorPinnedHeaderState
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInContent
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInPhase
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInState
import dev.marzahn.gloriana.ui.janitor.signin.UnsupportedJanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.app_name
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.chat_back
import dev.marzahn.gloriana.ui.resources.chats_start_new
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_title
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.resources.not_now
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.reorder_hint
import dev.marzahn.gloriana.ui.resources.reorder_kind
import dev.marzahn.gloriana.ui.resources.setup_back
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.resources.tavo_import_done
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsActions
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsContent
import dev.marzahn.gloriana.ui.importing.ImportInterruption
import dev.marzahn.gloriana.ui.settings.tavo.TavoImportResultContent
import dev.marzahn.gloriana.ui.setup.SetupFrame
import dev.marzahn.gloriana.ui.setup.SetupFrameActions
import dev.marzahn.gloriana.ui.setup.SetupStep
import dev.marzahn.gloriana.ui.summary.SummaryActions
import dev.marzahn.gloriana.ui.summary.SummaryContent
import dev.marzahn.gloriana.ui.summary.SummaryUiState
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.testing.touchBounds
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val TopInset = 40.dp
private val PhoneWidth = 400.dp
private val MediumWidth = 700.dp
private val ExpandedWidth = 1280.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TopRowInsetTest {
  private val idleBlock = EmptyBlock(
    icon = Res.drawable.ic_info_20,
    heading = "Nothing here",
    text = "Nothing here",
  )

  private val DpRect.centreY: Dp get() = (top + bottom) / 2

  private fun assertStartsOnTheInset(row: DpRect) =
    assertEquals(TopInset, row.top, "the row starts right under the top inset")

  private fun assertRowSitsOnTheInset(row: DpRect) {
    assertStartsOnTheInset(row)
    assertTrue(row.height >= PlatformMinimumTouchTarget, "the row $row is too small to touch")
  }

  private fun ComposeUiTest.backRowOnTheInset(label: String): DpRect =
    onNodeWithText(label).getBoundsInRoot().also(::assertRowSitsOnTheInset)

  private fun assertCentredIn(row: DpRect, control: DpRect) {
    assertTrue(control.top >= row.top && control.bottom <= row.bottom, "$control is cut off by its row $row")
    assertOn(row.centreY, control.centreY, "the control's centre")
  }

  @Test
  fun titleRowSitsOnTheTopInsetWithTheListClearUnderIt() = runComposeUiTest {
    val chatsTitle = runBlocking { getString(Res.string.destination_chats) }
    val createLabel = runBlocking { getString(Res.string.chats_start_new) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          TopLevelScreen(
            destination = Destination.Chats,
            content = TopLevelContent.Items(
              idle = idleBlock,
              controls = TitleControls(
                TitleCreate(onClick = {}, label = Res.string.create, description = Res.string.chats_start_new),
              ),
              scroll = rememberScrollState(),
              list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
            ),
            modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
          )
        }
      }
    }

    val titleBounds = onNodeWithText(chatsTitle).getBoundsInRoot()
    val create = onNodeWithContentDescription(createLabel).touchBounds()
    assertStartsOnTheInset(create)
    assertCentredIn(create, titleBounds)
    assertStacked("the title row" to create, "the list" to onNodeWithTag("list-start").getBoundsInRoot())
  }

  @Test
  fun libraryKindPickerSitsBetweenTheTitleRowAndTheList() = runComposeUiTest {
    val createLabel = runBlocking { getString(Res.string.create_title) }
    val pickerHeight = 36.dp
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          TopLevelScreen(
            destination = Destination.Library,
            content = TopLevelContent.Items(
              idle = idleBlock,
              controls = TitleControls(
                TitleCreate(onClick = {}, label = Res.string.add, description = Res.string.create_title),
              ),
              scroll = rememberScrollState(),
              list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
            ),
            modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
            kindPicker = { Box(Modifier.fillMaxWidth().height(pickerHeight).testTag("kind-picker")) },
          )
        }
      }
    }

    assertStacked(
      "the title row" to onNodeWithContentDescription(createLabel).touchBounds(),
      "the kind picker" to onNodeWithTag("kind-picker").getBoundsInRoot(),
      "the list" to onNodeWithTag("list-start").getBoundsInRoot(),
    )
  }

  @Test
  fun topLevelReorderModeKeepsTheHintBetweenTheTitleRowOrKindPickerAndTheList() {
    val hintText = runBlocking { getString(Res.string.reorder_hint) }
    val doneLabel = runBlocking { getString(Res.string.done) }
    val pickerHeight = 36.dp
    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
          GlorianaTheme(WidthClass.of(PhoneWidth)) {
            val scroll = rememberScrollState()
            TopLevelScreen(
              destination = Destination.Settings,
              content = TopLevelContent.Items(
                idle = idleBlock,
                controls = TitleControls(
                  reorder = ReorderControl("Connections", active = true, onStart = {}, onDone = {}, scroll = scroll),
                ),
                scroll = scroll,
                list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
              ),
              modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
            )
          }
        }
      }

      assertStacked(
        "the title row" to onNodeWithText(doneLabel).touchBounds(),
        "the hint" to onNodeWithText(hintText).getBoundsInRoot(),
        "the list" to onNodeWithTag("list-start").getBoundsInRoot(),
      )
    }

    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
          GlorianaTheme(WidthClass.of(PhoneWidth)) {
            val scroll = rememberScrollState()
            TopLevelScreen(
              destination = Destination.Library,
              content = TopLevelContent.Items(
                idle = idleBlock,
                controls = TitleControls(
                  reorder = ReorderControl("Personas", active = true, onStart = {}, onDone = {}, scroll = scroll),
                ),
                scroll = scroll,
                list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
              ),
              modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
              kindPicker = { Box(Modifier.fillMaxWidth().height(pickerHeight).testTag("kind-picker")) },
            )
          }
        }
      }

      assertStacked(
        "the title row" to onNodeWithText(doneLabel).touchBounds(),
        "the kind picker" to onNodeWithTag("kind-picker").getBoundsInRoot(),
        "the hint" to onNodeWithText(hintText).getBoundsInRoot(),
        "the list" to onNodeWithTag("list-start").getBoundsInRoot(),
      )
    }
  }

  @Test
  fun detailPageBackRowSitsOnTheTopInsetOnCompactAndMediumAndTheBodyStaysClearOfThePaneTopOnExpanded() {
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(WidthClass.of(width)) {
            DetailPage(
              back = PageBack("All Characters", onBack = {}, BackButtonShown.BelowTheWorkbench),
              modifier = Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
            ) {
              Box(Modifier.fillMaxWidth().height(20.dp).testTag("page-body"))
            }
          }
        }

        assertStacked(
          "the back row" to backRowOnTheInset("All Characters"),
          "the body" to onNodeWithTag("page-body").getBoundsInRoot(),
        )
      }
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(ExpandedWidth)) {
          DetailPage(
            back = PageBack("All Characters", onBack = {}, BackButtonShown.BelowTheWorkbench),
            modifier = Modifier.size(ExpandedWidth, 640.dp),
          ) {
            Box(Modifier.fillMaxWidth().height(20.dp).testTag("pane-body"))
          }
        }
      }

      val bodyTop = onNodeWithTag("pane-body").getBoundsInRoot().top
      assertTrue(bodyTop > 0.dp, "the body touches the top of the pane")
    }
  }

  @Test
  fun characterPageBackRowSitsOnTheTopInsetWithDetailHeaderUnderIt() {
    val allCharacters = runBlocking { getString(Res.string.all_characters) }
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(WidthClass.of(width)) {
            CharacterContent(
              state = newPage(),
              actions = PageActions(),
              modifier = Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
            )
          }
        }

        assertStacked(
          "the back row" to backRowOnTheInset(allCharacters),
          "the header" to onNodeWithTag(DETAIL_HEADER_TAG).getBoundsInRoot(),
        )
      }
    }
  }

  @Test
  fun shortcutButtonsBackRowSitsOnTheTopInsetOnCompactAndMediumNormalAndPinned() {
    val backLabel = runBlocking { getString(Res.string.back_to_settings) }
    val title = runBlocking { getString(Res.string.shortcut_buttons) }
    val reorderLabel = runBlocking { getString(Res.string.reorder_kind, title) }
    val buttons = listOf(
      ShortcutButton(Uuid.random(), ShortcutFields("Scene break", "---")),
      ShortcutButton(Uuid.random(), ShortcutFields("OOC", "(OOC: )")),
    )
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Settings)) {
            GlorianaTheme(WidthClass.of(width)) {
              ShortcutButtonsContent(
                listing = Listing.Loaded(buttons, defaultId = null),
                actions = ShortcutButtonsActions(),
                moves = rememberUnstoredMoves(),
                modifier = Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
              )
            }
          }
        }

        backRowOnTheInset(backLabel)

        onNodeWithContentDescription(reorderLabel).performClick()
        backRowOnTheInset(backLabel)
      }
    }
  }

  @Test
  fun summaryBackRowSitsOnTheTopInsetWithTitleUnderIt() {
    val backToChat = runBlocking { getString(Res.string.back_to_chat) }
    val summaryTitle = runBlocking { getString(Res.string.summary_title) }
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(WidthClass.of(width)) {
            SummaryContent(
              state = SummaryUiState.Loading,
              actions = SummaryActions({}, {}, {}, {}, {}),
              modifier = Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
            )
          }
        }

        assertStacked(
          "the back row" to backRowOnTheInset(backToChat),
          "the title" to onNodeWithText(summaryTitle).getBoundsInRoot(),
        )
      }
    }
  }

  @Test
  fun tavoImportResultBackRowSitsOnTheTopInsetWithTitleUnderIt() {
    val settingsLabel = runBlocking { getString(Res.string.destination_settings) }
    val importDone = runBlocking { getString(Res.string.tavo_import_done) }
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(WidthClass.of(width)) {
            TavoImportResultContent(
              fileName = "backup.zip",
              report = TavoBackupImportReport(emptyList(), emptyList(), emptyList()),
              interruption = ImportInterruption.None,
              otherImportRunning = false,
              onBack = {},
              onPickAnother = {},
              modifier = Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
            )
          }
        }

        assertStacked(
          "the back row" to backRowOnTheInset(settingsLabel),
          "the title" to onNodeWithText(importDone).getBoundsInRoot(),
        )
      }
    }
  }

  @Test
  fun janitorSignInBackRowSitsOnTheTopInsetWithTitleUnderIt() = runComposeUiTest {
    val janitorTitle = runBlocking { getString(Res.string.janitor_title) }
    val signInTitle = runBlocking { getString(Res.string.janitor_sign_in_title) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          Box(Modifier.size(PhoneWidth, 640.dp)) {
            JanitorSignInContent(
              state = JanitorSignInState(
                loginUrl = null,
                apiBaseUrl = null,
                phase = JanitorSignInPhase.LoadFailed,
              ),
              webViewHost = UnsupportedJanitorSignInWebViewHost,
              onClose = {},
              onWebViewResult = {},
              onRetry = {},
            )
          }
        }
      }
    }

    assertStacked(
      "the back row" to backRowOnTheInset(janitorTitle),
      "the title" to onNodeWithText(signInTitle).getBoundsInRoot(),
    )
  }

  @Test
  fun chatHeaderSitsOnTheTopInsetOnCompactAndMediumWithItsBackButtonCentred() {
    val chatBack = runBlocking { getString(Res.string.chat_back) }
    listOf(PhoneWidth, MediumWidth).forEach { width ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(WidthClass.of(width)) {
            Box(Modifier.size(width, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset))) {
              ChatHeader(
                state = ChatPageState.CouldNotLoad,
                panel = HeaderPanel(standing = false, standingOpen = false),
                actions = HeaderActions(onBack = {}, onTogglePanel = { _, _ -> }),
                modifier = Modifier.testTag("chat-header"),
              )
            }
          }
        }

        val header = onNodeWithTag("chat-header").getBoundsInRoot()
        assertRowSitsOnTheInset(header)
        assertCentredIn(header, onNodeWithContentDescription(chatBack).getBoundsInRoot())
      }
    }
  }

  @Test
  fun pickerHeaderAndGreetingReaderSitOnTheTopInsetOnCompact() {
    val pickerBack = runBlocking { getString(Res.string.picker_back) }
    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          PickerDialog(onDismiss = {}, safeArea = WindowInsets(top = TopInset)) { frame ->
            PickerHeader("Persona", frame.exit, onExit = {}, modifier = Modifier.testTag("picker-header"))
          }
        }
      }

      val header = onNodeWithTag("picker-header").getUnclippedBoundsInRoot()
      assertRowSitsOnTheInset(header)
      assertCentredIn(header, onNodeWithContentDescription(pickerBack).getUnclippedBoundsInRoot())
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          PickerDialog(onDismiss = {}, safeArea = WindowInsets(top = TopInset)) {
            GreetingReader(greetings = listOf("Hello there."), start = 0, onUse = {}, onBack = {})
          }
        }
      }

      assertStartsOnTheInset(onNodeWithContentDescription(pickerBack).touchBounds())
    }
  }

  @Test
  fun setupTopRowSitsOnTheTopInset() = runComposeUiTest {
    val setupBack = runBlocking { getString(Res.string.setup_back) }
    setContent {
      GlorianaTheme(WidthClass.of(PhoneWidth)) {
        SetupFrame(
          step = SetupStep.Connection,
          actions = SetupFrameActions(onBack = {}, onSkipSetup = {}, onSkipStep = {}),
          primary = null,
          modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset)),
        ) {
          Text("Step body")
        }
      }
    }

    assertStacked(
      "the back row" to backRowOnTheInset(setupBack),
      "the progress" to onNodeWithText("Step 1 of 4", substring = true).getBoundsInRoot(),
    )
  }

  @Test
  fun janitorBrowseBarSitsOnTheTopInset() = runComposeUiTest {
    val allCharacters = runBlocking { getString(Res.string.all_characters) }
    setContent {
      GlorianaTheme(WidthClass.of(PhoneWidth)) {
        Box(Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(WindowInsets(top = TopInset))) {
          JanitorBrowseHeader(
            state = JanitorBrowseState(),
            headerState = JanitorPinnedHeaderState(),
            search = JanitorHeaderSearch(
              focusRequester = FocusRequester(),
              collapseWithTitle = false,
              density = ListDensity.Screen,
              onExpandAndFocus = {},
            ),
            showBack = true,
            contentInset = 16.dp,
            onBack = {},
            onSignIn = {},
            onIntent = {},
          )
        }
      }
    }

    assertRowSitsOnTheInset(onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot())
    backRowOnTheInset(allCharacters)
  }

  @Test
  fun fullScreenAvatarTopBarSitsOnTheTopInset() = runComposeUiTest {
    val closeLabel = runBlocking { getString(Res.string.close) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          FullScreenAvatar(name = "Aria", bitmap = ImageBitmap(16, 16), onClose = {})
        }
      }
    }

    assertRowSitsOnTheInset(onNodeWithContentDescription(closeLabel).getUnclippedBoundsInRoot())
  }

  @Test
  fun passphraseLaunchPromptHasNoTopPaddingAboveItsBlockWhenItScrolls() = runComposeUiTest {
    val appName = runBlocking { getString(Res.string.app_name) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          Box(Modifier.size(PhoneWidth, 240.dp)) {
            UnlockContent(
              gate = KeysGate.Unlocking(entry = UnlockEntry(), holding = 1),
              onIntent = {},
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }

    val mark = onNodeWithContentDescription(appName).getBoundsInRoot()
    assertEquals(TopInset, mark.top)
  }

  @Test
  fun passphraseLaunchPromptCentresItsBlockUnderTheInsetWhenItFits() = runComposeUiTest {
    val appName = runBlocking { getString(Res.string.app_name) }
    val notNow = runBlocking { getString(Res.string.not_now) }
    val viewportHeight = 740.dp
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          Box(Modifier.size(PhoneWidth, viewportHeight)) {
            UnlockContent(
              gate = KeysGate.Unlocking(entry = UnlockEntry(), holding = 1),
              onIntent = {},
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }

    val topGap = onNodeWithContentDescription(appName).getBoundsInRoot().top - TopInset
    val bottomGap = viewportHeight - onNodeWithText(notNow).touchBounds().bottom
    assertOn(topGap, bottomGap, "the gap under the block")
  }

  @Test
  fun passphraseLaunchPromptScrollsFromTopInsetClearOfTheBottomWhenBottomPaddingExceedsViewport() {
    val appName = runBlocking { getString(Res.string.app_name) }
    val notNow = runBlocking { getString(Res.string.not_now) }
    var blockHeight = 0.dp
    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
          GlorianaTheme(WidthClass.of(PhoneWidth)) {
            Box(Modifier.size(PhoneWidth, 740.dp)) {
              UnlockContent(
                gate = KeysGate.Unlocking(entry = UnlockEntry(), holding = 1),
                onIntent = {},
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
        }
      }
      blockHeight = onNodeWithText(notNow).touchBounds().bottom -
        onNodeWithContentDescription(appName).getBoundsInRoot().top
    }

    val tightViewportHeight: Dp = TopInset + blockHeight + 8.dp
    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
          GlorianaTheme(WidthClass.of(PhoneWidth)) {
            Box(Modifier.size(PhoneWidth, tightViewportHeight)) {
              UnlockContent(
                gate = KeysGate.Unlocking(entry = UnlockEntry(), holding = 1),
                onIntent = {},
                modifier = Modifier.fillMaxSize().testTag("unlock-root"),
              )
            }
          }
        }
      }

      assertEquals(TopInset, onNodeWithContentDescription(appName).getBoundsInRoot().top)
      onNodeWithTag("unlock-root").performTouchInput { swipeUp() }
      val lastButton = onNodeWithText(notNow).touchBounds()
      val restingGap = tightViewportHeight - TopInset - blockHeight
      val gapAfterScroll = tightViewportHeight - lastButton.bottom
      assertTrue(gapAfterScroll > restingGap, "scrolling leaves $lastButton only $gapAfterScroll above the bottom")
    }
  }
}
