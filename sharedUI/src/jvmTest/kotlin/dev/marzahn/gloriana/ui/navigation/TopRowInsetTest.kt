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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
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
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val TopInset = 40.dp
private val PhoneWidth = 400.dp
private val MediumWidth = 700.dp
private val ExpandedWidth = 1280.dp
private val TopRowMinHeight = 48.dp
private val DrawnControlHeight = 40.dp
private val ControlCentreOffset = (TopRowMinHeight - DrawnControlHeight) / 2
private val ChatHeaderExpandedHeight = 56.dp

@OptIn(ExperimentalTestApi::class)
class TopRowInsetTest {
  private val idleBlock = EmptyBlock(
    icon = Res.drawable.ic_info_20,
    heading = "Nothing here",
    text = "Nothing here",
  )

  @Test
  fun titleRowSitsOnTheTopInsetAt48DpWithPinnedBottom8DpUnderIt() = runComposeUiTest {
    val chatsTitle = runBlocking { getString(Res.string.destination_chats) }
    val createLabel = runBlocking { getString(Res.string.chats_start_new) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          TopLevelScreen(
            destination = Destination.Chats,
            content = TopLevelContent.Items(
              idle = idleBlock,
              create = TitleCreate(onClick = {}, label = Res.string.create, description = Res.string.chats_start_new),
              scroll = rememberScrollState(),
              list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
            ),
            modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
          )
        }
      }
    }

    val titleBounds = onNodeWithText(chatsTitle).getBoundsInRoot()
    val createBounds = onNodeWithContentDescription(createLabel).getBoundsInRoot()
    val listTop = onNodeWithTag("list-start").getBoundsInRoot().top
    assertEquals(TopInset + TopRowMinHeight + 8.dp, listTop)
    assertEquals(TopInset + ControlCentreOffset, createBounds.top)
    assertEquals(DrawnControlHeight, createBounds.height)
    assertTrue(titleBounds.top >= TopInset && titleBounds.bottom <= TopInset + TopRowMinHeight)
  }

  @Test
  fun libraryKindPickerSits8DpUnderThe48DpTitleRowAnd12DpAboveTheList() = runComposeUiTest {
    val pickerHeight = 36.dp
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          TopLevelScreen(
            destination = Destination.Library,
            content = TopLevelContent.Items(
              idle = idleBlock,
              create = TitleCreate(onClick = {}, label = Res.string.add, description = Res.string.create_title),
              scroll = rememberScrollState(),
              list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
            ),
            modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
            kindPicker = { Box(Modifier.fillMaxWidth().height(pickerHeight).testTag("kind-picker")) },
          )
        }
      }
    }

    val pickerBounds = onNodeWithTag("kind-picker").getBoundsInRoot()
    val listTop = onNodeWithTag("list-start").getBoundsInRoot().top
    assertEquals(TopInset + TopRowMinHeight + 8.dp, pickerBounds.top)
    assertEquals(pickerBounds.bottom + 12.dp, listTop)
  }

  @Test
  fun topLevelReorderModeKeeps8DpUnderTitleRowWithAndWithoutKindPicker() {
    val hintText = runBlocking { getString(Res.string.reorder_hint) }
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
                reorder = ReorderControl("Connections", active = true, onStart = {}, onDone = {}, scroll = scroll),
                scroll = scroll,
                list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
              ),
              modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
            )
          }
        }
      }

      val hintBounds = onNodeWithText(hintText).getBoundsInRoot()
      val listTop = onNodeWithTag("list-start").getBoundsInRoot().top
      val expectedHintTop = TopInset + TopRowMinHeight + 8.dp
      assertTrue(abs((hintBounds.top + hintBounds.bottom - listTop - expectedHintTop).value) <= 1f)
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
                reorder = ReorderControl("Personas", active = true, onStart = {}, onDone = {}, scroll = scroll),
                scroll = scroll,
                list = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("list-start")) },
              ),
              modifier = Modifier.size(PhoneWidth, 640.dp).windowInsetsPadding(ShellInsets.topLevelScreen),
              kindPicker = { Box(Modifier.fillMaxWidth().height(pickerHeight).testTag("kind-picker")) },
            )
          }
        }
      }

      val pickerBounds = onNodeWithTag("kind-picker").getBoundsInRoot()
      val hintBounds = onNodeWithText(hintText).getBoundsInRoot()
      val listTop = onNodeWithTag("list-start").getBoundsInRoot().top
      assertEquals(TopInset + TopRowMinHeight + 8.dp, pickerBounds.top)
      assertTrue(abs((hintBounds.top + hintBounds.bottom - listTop - (pickerBounds.bottom + 12.dp)).value) <= 1f)
    }
  }

  @Test
  fun detailPageBackRowSitsOnTheTopInsetAt48DpOnCompactAndMediumWith8DpUnderItAnd8DpOnExpanded() {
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

        val back = onNodeWithContentDescription("All Characters").getBoundsInRoot()
        val bodyTop = onNodeWithTag("page-body").getBoundsInRoot().top
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)
        assertEquals(TopInset + TopRowMinHeight + 8.dp, bodyTop)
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

      assertEquals(8.dp, onNodeWithTag("pane-body").getBoundsInRoot().top)
    }
  }

  @Test
  fun characterPageBackRowSitsOnTheTopInsetWithDetailHeader8DpUnderIt() {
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

        val back = onNodeWithContentDescription(allCharacters).getBoundsInRoot()
        val header = onNodeWithTag(DETAIL_HEADER_TAG).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)
        assertEquals(TopInset + TopRowMinHeight + 8.dp, header.top)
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

        val back = onNodeWithContentDescription(backLabel).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)

        onNodeWithContentDescription(reorderLabel).performClick()
        val pinnedBack = onNodeWithContentDescription(backLabel).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, pinnedBack.top)
        assertEquals(DrawnControlHeight, pinnedBack.height)
      }
    }
  }

  @Test
  fun summaryBackRowSitsOnTheTopInsetWithTitle8DpUnderIt() {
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

        val back = onNodeWithContentDescription(backToChat).getBoundsInRoot()
        val heading = onNodeWithText(summaryTitle).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)
        assertEquals(TopInset + TopRowMinHeight + 8.dp, heading.top)
      }
    }
  }

  @Test
  fun tavoImportResultBackRowSitsOnTheTopInsetWithTitle8DpUnderIt() {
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

        val back = onNodeWithContentDescription(settingsLabel).getBoundsInRoot()
        val heading = onNodeWithText(importDone).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)
        assertEquals(TopInset + TopRowMinHeight + 8.dp, heading.top)
      }
    }
  }

  @Test
  fun janitorSignInBackRowSitsOnTheTopInsetWithTitle8DpUnderIt() = runComposeUiTest {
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

    val back = onNodeWithContentDescription(janitorTitle).getBoundsInRoot()
    val heading = onNodeWithText(signInTitle).getBoundsInRoot()
    assertEquals(TopInset + ControlCentreOffset, back.top)
    assertEquals(DrawnControlHeight, back.height)
    assertEquals(TopInset + TopRowMinHeight + 8.dp, heading.top)
  }

  @Test
  fun chatHeaderSitsOnTheTopInsetAt48DpOnCompactAndMediumAndStays56DpOnExpanded() {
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
        assertEquals(TopInset, header.top)
        assertEquals(TopRowMinHeight, header.height)
        val back = onNodeWithContentDescription(chatBack).getBoundsInRoot()
        assertEquals(TopInset + ControlCentreOffset, back.top)
        assertEquals(DrawnControlHeight, back.height)
      }
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(ExpandedWidth)) {
          Box(Modifier.size(ExpandedWidth, 640.dp)) {
            ChatHeader(
              state = ChatPageState.CouldNotLoad,
              panel = HeaderPanel(standing = true, standingOpen = false),
              actions = HeaderActions(onBack = {}, onTogglePanel = { _, _ -> }),
              modifier = Modifier.testTag("chat-header"),
            )
          }
        }
      }

      assertEquals(ChatHeaderExpandedHeight, onNodeWithTag("chat-header").getBoundsInRoot().height)
    }
  }

  @Test
  fun pickerHeaderAndGreetingReaderSitOnTheTopInsetAt48DpOnCompact() {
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
      assertEquals(TopInset, header.top)
      assertEquals(TopRowMinHeight, header.height)
      val back = onNodeWithContentDescription(pickerBack).getUnclippedBoundsInRoot()
      assertEquals(TopInset + ControlCentreOffset, back.top)
      assertEquals(DrawnControlHeight, back.height)
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          PickerDialog(onDismiss = {}, safeArea = WindowInsets(top = TopInset)) {
            GreetingReader(greetings = listOf("Hello there."), start = 0, onUse = {}, onBack = {})
          }
        }
      }

      val back = onNodeWithContentDescription(pickerBack).getUnclippedBoundsInRoot()
      assertEquals(TopInset + ControlCentreOffset, back.top)
      assertEquals(DrawnControlHeight, back.height)
    }
  }

  @Test
  fun setupTopRowSitsOnTheTopInsetAt48Dp() = runComposeUiTest {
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

    val back = onNodeWithContentDescription(setupBack).getBoundsInRoot()
    val progressTop = onNodeWithText("Step 2 of 5", substring = true).getBoundsInRoot().top
    assertEquals(TopInset + ControlCentreOffset, back.top)
    assertEquals(DrawnControlHeight, back.height)
    assertEquals(TopInset + TopRowMinHeight, progressTop)
  }

  @Test
  fun janitorBrowseBarSitsOnTheTopInsetAt48Dp() = runComposeUiTest {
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

    val bar = onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot()
    val back = onNodeWithContentDescription(allCharacters).getBoundsInRoot()
    assertEquals(TopInset, bar.top)
    assertEquals(TopRowMinHeight, bar.height)
    assertEquals(TopInset + ControlCentreOffset, back.top)
    assertEquals(DrawnControlHeight, back.height)
  }

  @Test
  fun fullScreenAvatarTopBarSitsOnTheTopInsetAt48Dp() = runComposeUiTest {
    val closeLabel = runBlocking { getString(Res.string.close) }
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = TopInset)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          FullScreenAvatar(name = "Aria", bitmap = ImageBitmap(16, 16), onClose = {})
        }
      }
    }

    val closeButton = onNodeWithContentDescription(closeLabel).getUnclippedBoundsInRoot()
    assertEquals(TopInset, closeButton.top)
    assertEquals(TopRowMinHeight, closeButton.height)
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
    val bottomGap = viewportHeight - (onNodeWithText(notNow).getBoundsInRoot().bottom + ControlCentreOffset)
    assertTrue(abs((topGap - bottomGap).value) <= 1f, "topGap=$topGap bottomGap=$bottomGap")
  }

  @Test
  fun passphraseLaunchPromptScrollsFromTopInsetWith24DpBottomGapWhenBottomPaddingExceedsViewport() {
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
      blockHeight = (onNodeWithText(notNow).getBoundsInRoot().bottom + ControlCentreOffset) -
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
      val bottomGapAfterScroll = tightViewportHeight -
        (onNodeWithText(notNow).getBoundsInRoot().bottom + ControlCentreOffset)
      assertTrue(abs((bottomGapAfterScroll - 24.dp).value) <= 1f, "bottomGapAfterScroll=$bottomGapAfterScroll")
    }
  }
}
