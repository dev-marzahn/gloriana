package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.HeaderTile
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val ViewportWidth = 300.dp
private val ClipViewportHeight = 600.dp
private val ReducedBarViewportHeight = 500.dp
private val ListHeaderHeight = 140.dp
private val ListFooterHeight = 400.dp
private val PageHeaderHeight = 40.dp
private val PageBodyHeight = 500.dp
private const val PROBE_MARGIN_X = 20f
private const val MID_BACK_ADVANCE_MILLIS = 144L
private const val SETTLE_ADVANCE_MILLIS = 1_000L

private data class ClipDetailKey(val id: Uuid, val label: String, val kind: SharedItemKind) : SharedContainerRoute {
  override val sharedContainerKey: String get() = SharedItem(kind, id).containerKey
}

private fun SharedItemKind.destination(): Destination = when (this) {
  SharedItemKind.Chat -> Destination.Chats
  SharedItemKind.Persona, SharedItemKind.Preset, SharedItemKind.Lorebook, SharedItemKind.RegexSet -> Destination.Library
  SharedItemKind.Connection -> Destination.Settings
}

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ContainerTransformTest {
  @Test
  fun backFromPersonaRowClipsTallPageToShrinkingContainer() = runComposeUiTest {
    assertContainerClipsOnBack(SharedItemKind.Persona)
  }

  @Test
  fun backFromPresetRowClipsTallPageToShrinkingContainer() = runComposeUiTest {
    assertContainerClipsOnBack(SharedItemKind.Preset)
  }

  @Test
  fun backFromLorebookRowClipsTallPageToShrinkingContainer() = runComposeUiTest {
    assertContainerClipsOnBack(SharedItemKind.Lorebook)
  }

  @Test
  fun backFromChatRowClipsTallPageToShrinkingContainer() = runComposeUiTest {
    assertContainerClipsOnBack(SharedItemKind.Chat)
  }

  @Test
  fun reducedMotionBottomBarSwitchesInSameFrameAsPage() = runComposeUiTest {
    val chatId = Uuid.random()
    lateinit var navigator: ShellNavigator
    var barBackground = Color.Unspecified
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = reducedMotionChatEntries(navigator, chatId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
        barBackground = GlorianaTheme.colors.rail
        WithoutSystemBars {
          Box(Modifier.size(ViewportWidth, ReducedBarViewportHeight)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    val barStrip = Rect(
      PROBE_MARGIN_X,
      ReducedBarViewportHeight.value - 60f,
      ViewportWidth.value - PROBE_MARGIN_X,
      ReducedBarViewportHeight.value - 10f,
    )
    assertTrue(
      onRoot().captureToImage().hasColorIn(barStrip) { it.near(barBackground) },
      "Bottom bar should be drawn at root before push",
    )

    onNodeWithText("Test Alpha").performClick()
    assertBarMatchesPageEveryFrame("Push", barStrip, barBackground)
    assertTrue(onRoot().captureToImage().hasColor(::isBlue), "Chat screen should be shown after push")

    runOnIdle { navigator.pop(Destination.Chats) }
    assertBarMatchesPageEveryFrame("Back", barStrip, barBackground)
    assertTrue(onRoot().captureToImage().hasColor(::isRed), "Chats list should be shown after Back")
  }

  private fun ComposeUiTest.assertContainerClipsOnBack(kind: SharedItemKind) {
    val itemId = Uuid.random()
    val destination = kind.destination()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(destination)
      val entries = tallContainerEntries(navigator, destination, itemId, kind)
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(ViewportWidth, ClipViewportHeight)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    onNodeWithText("User").performClick()
    mainClock.advanceTimeBy(SETTLE_ADVANCE_MILLIS)
    assertTrue(onRoot().captureToImage().hasColor(::isGreen), "$kind page should be shown once push settles")

    runOnIdle { navigator.pop(destination) }
    mainClock.advanceTimeBy(MID_BACK_ADVANCE_MILLIS)
    val midBack = onRoot().captureToImage()
    val probeLeft = PROBE_MARGIN_X
    val probeRight = ViewportWidth.value - PROBE_MARGIN_X
    val rowTop = ListHeaderHeight.value
    val aboveContainer = Rect(probeLeft, 4f, probeRight, PageHeaderHeight.value - 4f)
    val insideContainer = Rect(probeLeft, rowTop + 20f, probeRight, rowTop + 80f)
    val belowContainer = Rect(probeLeft, ClipViewportHeight.value - 100f, probeRight, ClipViewportHeight.value - 40f)
    assertTrue(
      midBack.hasColorIn(insideContainer, ::hasGreenTint),
      "$kind page should still be visible inside the shrinking container mid-Back",
    )
    assertFalse(
      midBack.hasColorIn(aboveContainer, ::hasGreenTint),
      "$kind page drew above the shrinking container on Back",
    )
    assertFalse(
      midBack.hasColorIn(belowContainer, ::hasGreenTint),
      "$kind page drew below the shrinking container on Back",
    )

    mainClock.advanceTimeBy(SETTLE_ADVANCE_MILLIS)
    assertEquals(1, navigator.stack(destination).size)
  }

  private fun ComposeUiTest.assertBarMatchesPageEveryFrame(
    direction: String,
    barStrip: Rect,
    barBackground: Color,
  ) {
    repeat(10) { frame ->
      val image = onRoot().captureToImage()
      val showsList = image.hasColor(::isRed)
      val showsChat = image.hasColor(::isBlue)
      val showsBar = image.hasColorIn(barStrip) { it.near(barBackground) }
      assertFalse(showsList && showsChat, "$direction frame $frame drew both screens at once")
      if (showsChat) {
        assertFalse(showsBar, "$direction frame $frame drew bottom bar alongside chat page")
      }
      if (showsList) {
        assertTrue(showsBar, "$direction frame $frame hid bottom bar while list was still shown")
      }
      mainClock.advanceTimeByFrame()
    }
  }

  @Composable
  private fun tallContainerEntries(
    navigator: ShellNavigator,
    destination: Destination,
    itemId: Uuid,
    kind: SharedItemKind,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    val shared = SharedItem(kind, itemId)
    return Destination.entries.associateWith { dest ->
      rememberDecoratedNavEntries(navigator.stack(dest), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          when (key) {
            is ClipDetailKey -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(PageHeaderHeight).background(Color.Green))
              DetailHeader(
                tile = { Box(Modifier.size(HeaderTile).background(Color.Gray)) },
                name = PageName.Named(key.label),
                meta = {},
                shared = shared,
              )
              Box(Modifier.fillMaxWidth().height(PageBodyHeight).background(Color.Green))
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
              item(key = "header") {
                Box(Modifier.fillMaxWidth().height(ListHeaderHeight).background(Color.Red))
              }
              item(key = itemId.toString()) {
                ListRow(
                  name = "User",
                  line = null,
                  onClick = { navigator.replaceTop(destination, ClipDetailKey(itemId, "User", kind)) },
                  avatar = { Box(Modifier.size(AvatarSize.List.side).background(Color.Gray)) },
                  shared = shared,
                )
              }
              item(key = "footer") {
                Box(Modifier.fillMaxWidth().height(ListFooterHeight).background(Color.Blue))
              }
            }
          }
        }
      }
    }
  }

  @Composable
  private fun reducedMotionChatEntries(
    navigator: ShellNavigator,
    chatId: Uuid,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    val shared = SharedItem.chat(chatId)
    return Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          when (key) {
            is ClipDetailKey -> Column(Modifier.fillMaxSize()) {
              Spacer(Modifier.weight(1f))
              Box(Modifier.fillMaxWidth().height(80.dp).background(Color.Blue))
            }
            else -> Column(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxWidth().height(80.dp).background(Color.Red))
              ListRow(
                name = "Test Alpha",
                line = null,
                onClick = {
                  navigator.replaceTop(Destination.Chats, ClipDetailKey(chatId, "Test Alpha", SharedItemKind.Chat))
                },
                avatar = { Box(Modifier.size(AvatarSize.List.side).background(Color.Gray)) },
                shared = shared,
              )
            }
          }
        }
      }
    }
  }
}
