package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.ui.components.Avatar
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.HeaderTile
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.tileSize
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookFonts
import dev.marzahn.gloriana.ui.theme.LookShapes
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.defaultLookTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private data class FakeDetailKey(val id: Uuid, val label: String) : NavKey
private data class FakeChildKey(val parentId: Uuid, val label: String) : NavKey

@OptIn(ExperimentalTestApi::class)
class NavigationMotionTest {
  private val motion = defaultLookTokens(LookFonts(FontFamily.Default, FontFamily.Default)).motion

  @Test
  fun defaultMotionTokensMatchSpec() {
    assertEquals(150, motion.standard.durationMillis)
    assertEquals(300, motion.enter.durationMillis)
    assertEquals(200, motion.exit.durationMillis)
    assertEquals(300, motion.emphasized.durationMillis)
    assertEquals(250, motion.navigate.durationMillis)
    assertEquals(motion.emphasized.easing, motion.navigate.easing)
    assertEquals(75, motion.fadeThroughOut.durationMillis)
    assertEquals(motion.exit.easing, motion.fadeThroughOut.easing)
    assertEquals(175, motion.fadeThroughIn.durationMillis)
    assertEquals(75, motion.fadeThroughIn.delayMillis)
    assertEquals(motion.enter.easing, motion.fadeThroughIn.easing)
  }

  @Test
  fun sharedItemKeysFollowKindIdPartFormat() {
    val id = Uuid.parse("01900000-0000-7000-8000-000000000001")
    assertEquals("chat/$id/picture", SharedItem.chat(id).pictureKey)
    assertEquals("chat/$id/name", SharedItem.chat(id).nameKey)
    assertEquals("persona/$id/picture", SharedItem.persona(id).pictureKey)
    assertEquals("persona/$id/name", SharedItem.persona(id).nameKey)
    assertEquals("preset/$id/picture", SharedItem.preset(id).pictureKey)
    assertEquals("preset/$id/name", SharedItem.preset(id).nameKey)
    assertEquals("lorebook/$id/picture", SharedItem.lorebook(id).pictureKey)
    assertEquals("lorebook/$id/name", SharedItem.lorebook(id).nameKey)
    assertEquals("connection/$id/picture", SharedItem.connection(id).pictureKey)
    assertEquals("connection/$id/name", SharedItem.connection(id).nameKey)
  }

  @Test
  fun morphingRoundedShapeInterpolatesRadiusByCurrentSide() = runComposeUiTest {
    val density = Density(1f)
    lateinit var shapes: LookShapes
    lateinit var persona: MorphingRoundedShape
    lateinit var tile: MorphingRoundedShape
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        shapes = GlorianaTheme.shapes
        persona = assertIs(personaMorphShape())
        tile = assertIs(tileMorphShape())
      }
    }
    runOnIdle {
      val personaStartSide = AvatarSize.List.side.value
      val personaEndSide = AvatarSize.Header.side.value
      val personaStartRadius = personaStartSide / 2f
      val panelRadius = shapes.panelRadius.value
      assertEquals(AvatarSize.List.side, persona.startSide)
      assertEquals(AvatarSize.Header.side, persona.endSide)
      assertEquals(personaStartRadius, radiusAt(persona, personaStartSide, density), 0.01f)
      assertEquals(
        (personaStartRadius + panelRadius) / 2f,
        radiusAt(persona, (personaStartSide + personaEndSide) / 2f, density),
        0.01f,
      )
      assertEquals(panelRadius, radiusAt(persona, personaEndSide, density), 0.01f)

      val tileStartSide = ListDensity.Screen.tileSize.value
      val tileEndSide = HeaderTile.value
      val controlRadius = shapes.controlRadius.value
      assertEquals(ListDensity.Screen.tileSize, tile.startSide)
      assertEquals(HeaderTile, tile.endSide)
      assertEquals(controlRadius, radiusAt(tile, tileStartSide, density), 0.01f)
      assertEquals(
        (controlRadius + panelRadius) / 2f,
        radiusAt(tile, (tileStartSide + tileEndSide) / 2f, density),
        0.01f,
      )
      assertEquals(panelRadius, radiusAt(tile, tileEndSide, density), 0.01f)
    }
  }

  @Test
  fun reducedMotionMakesEveryNavigationTransitionInstant() {
    val instantExit = fadeOut(snap())
    val ft = fadeThrough(motion, reducedMotion = true)
    assertEquals(EnterTransition.None, ft.targetContentEnter)
    assertEquals(instantExit, ft.initialContentExit)

    val push = PushTransitions(30, LayoutDirection.Ltr, motion, reducedMotion = true)
    listOf(push.forward(), push.backward()).forEach { transform ->
      assertEquals(EnterTransition.None, transform.targetContentEnter)
      assertEquals(instantExit, transform.initialContentExit)
    }
    val scrubbed = push.scrubbedBackward()
    assertEquals(EnterTransition.None, scrubbed.targetContentEnter)
    assertEquals(ExitTransition.None, scrubbed.initialContentExit)
    assertEquals(-1f, scrubbed.targetContentZIndex)

    val pane = DetailPaneTransitions(push, risePx = 16, motion = motion, reducedMotion = true)
    val a = entry(FakeDetailKey(Uuid.random(), "A"))
    val b = entry(FakeDetailKey(Uuid.random(), "B"))
    listOf(
      pane.between(emptyList(), listOf(a)),
      pane.between(listOf(a), listOf(b)),
      pane.between(listOf(a), listOf(a, b)),
      pane.between(listOf(a, b), listOf(a)),
    ).forEach { transform ->
      assertEquals(EnterTransition.None, transform.targetContentEnter)
      assertEquals(instantExit, transform.initialContentExit)
    }
  }

  @Test
  fun detailPaneDistinguishesPushBackAndItemSwitch() {
    val push = PushTransitions(30, LayoutDirection.Ltr, motion, reducedMotion = false)
    val pane = DetailPaneTransitions(push, risePx = 16, motion = motion, reducedMotion = false)
    val a = entry(FakeDetailKey(Uuid.random(), "A"))
    val b = entry(FakeDetailKey(Uuid.random(), "B"))
    val child = entry(FakeChildKey(Uuid.random(), "Child"))

    assertEquals(DetailPaneMove.Push, pane.move(listOf(a), listOf(a, child)))
    assertEquals(DetailPaneMove.Back, pane.move(listOf(a, child), listOf(a)))
    assertEquals(DetailPaneMove.Switch, pane.move(listOf(a), listOf(b)))
    assertEquals(DetailPaneMove.Switch, pane.move(listOf(a, child), listOf(b)))
    assertEquals(DetailPaneMove.Switch, pane.move(emptyList(), listOf(a)))
    assertEquals(DetailPaneMove.Switch, pane.move(listOf(a), emptyList()))
  }

  @Test
  fun sharedElementPushAndBackWorkOnCompactAndDoubleTapDoesNotDuplicate() = runComposeUiTest {
    val personaId = Uuid.random()
    val presetId = Uuid.random()
    var detailEntries = 0
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Library)
      val entries = fakeLibraryEntries(navigator, personaId, presetId) { detailEntries++ }
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
        }
      }
    }

    mainClock.autoAdvance = false
    onNodeWithText("Aria").performClick()
    mainClock.advanceTimeByFrame()
    onNodeWithText("Aria").performClick()
    mainClock.advanceTimeBy(125L)
    mainClock.advanceTimeBy(200L)
    assertEquals(2, navigator.stack(Destination.Library).size)
    assertEquals(1, detailEntries)
    onNodeWithTag("detail-Aria").assertIsDisplayed()

    runOnIdle { navigator.pop(Destination.Library) }
    mainClock.advanceTimeBy(125L)
    mainClock.advanceTimeBy(200L)
    assertEquals(1, navigator.stack(Destination.Library).size)
    onNodeWithText("Aria").assertIsDisplayed()
  }

  @androidx.compose.runtime.Composable
  private fun fakeLibraryEntries(
    navigator: ShellNavigator,
    personaId: Uuid,
    presetId: Uuid,
    onDetailEntered: () -> Unit,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    return Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
        NavEntry(key) {
          when (key) {
            is FakeDetailKey -> {
              DisposableEffect(key) {
                onDetailEntered()
                onDispose {}
              }
              Column(Modifier.fillMaxSize().testTag("detail-${key.label}")) {
                DetailHeader(
                  tile = { Avatar(key.id, key.label, AvatarSize.Header) },
                  name = PageName.Named(key.label),
                  meta = {},
                  shared = SharedItem.persona(key.id),
                )
              }
            }
            else -> Column(Modifier.fillMaxSize()) {
              ListRow(
                name = "Aria",
                line = null,
                onClick = { navigator.replaceTop(Destination.Library, FakeDetailKey(personaId, "Aria")) },
                avatar = { Avatar(personaId, "Aria", AvatarSize.List) },
                shared = SharedItem.persona(personaId),
              )
              ListRow(
                name = "Default Preset",
                line = null,
                onClick = { navigator.replaceTop(Destination.Library, FakeDetailKey(presetId, "Default Preset")) },
                avatar = { RowTile(Res.drawable.ic_view_list, ListDensity.Screen) },
                shared = SharedItem.preset(presetId),
              )
            }
          }
        }
      }
    }
  }

  @Test
  fun rotationBetweenCompactAndExpandedKeepsOpenItemWithoutSharedKeyConflict() = runComposeUiTest {
    val personaId = Uuid.random()
    var widthClass by mutableStateOf(WidthClass.Compact)
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Library)
      val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
      val entries = Destination.entries.associateWith { destination ->
        rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
          NavEntry(key, contentKey = key.toString()) {
            when (key) {
              is PersonaRoute.Saved -> Column(Modifier.fillMaxSize().testTag("detail-Aria")) {
                DetailHeader(
                  tile = { Avatar(key.id, "Aria", AvatarSize.Header) },
                  name = PageName.Named("Aria"),
                  meta = {},
                  shared = SharedItem.persona(key.id),
                )
              }
              else -> TopLevelScreen(
                Destination.Library,
                TopLevelContent.Items(
                  idle = EmptyBlock(Res.drawable.ic_person, "Nothing picked", "Pick one"),
                  listInset = 0.dp,
                ) {
                  ListRow(
                    name = "Aria",
                    line = null,
                    onClick = { navigator.replaceTop(Destination.Library, PersonaRoute.Saved(personaId)) },
                    avatar = { Avatar(personaId, "Aria", AvatarSize.List) },
                    shared = SharedItem.persona(personaId),
                  )
                },
              )
            }
          }
        }
      }
      GlorianaTheme(widthClass, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(if (widthClass == WidthClass.Expanded) 1000.dp else 400.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    onNodeWithText("Aria").performClick()
    waitForIdle()
    onNodeWithTag("detail-Aria").assertIsDisplayed()

    widthClass = WidthClass.Expanded
    waitForIdle()
    onNodeWithTag("detail-Aria").assertIsDisplayed()
    assertEquals(2, navigator.stack(Destination.Library).size)

    widthClass = WidthClass.Compact
    waitForIdle()
    onNodeWithTag("detail-Aria").assertIsDisplayed()
    assertEquals(2, navigator.stack(Destination.Library).size)
  }

  @Test
  fun reducedMotionPushAndBackNeverDrawBothScreensInOneFrame() = runComposeUiTest {
    val chatId = Uuid.random()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = fakeChatEntries(navigator, chatId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
        WithoutSystemBars {
          Box(Modifier.size(300.dp, 400.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    onNodeWithText("Test Alpha").performClick()
    assertNeverDrawsBothScreens("Push")
    assertTrue(onRoot().captureToImage().hasColor(::isBlue), "Chat screen should be shown after push")

    runOnIdle { navigator.pop(Destination.Chats) }
    assertNeverDrawsBothScreens("Back")
    assertTrue(onRoot().captureToImage().hasColor(::isRed), "Chats list should be shown after Back")
  }

  private fun ComposeUiTest.assertNeverDrawsBothScreens(direction: String) {
    repeat(10) { frame ->
      val image = onRoot().captureToImage()
      val both = image.hasColor(::isRed) && image.hasColor(::isBlue)
      assertFalse(both, "$direction frame $frame drew both screens at once")
      mainClock.advanceTimeByFrame()
    }
  }

  @Composable
  private fun fakeChatEntries(
    navigator: ShellNavigator,
    chatId: Uuid,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    return Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          when (key) {
            is FakeDetailKey -> Column(Modifier.fillMaxSize()) {
              Spacer(Modifier.weight(1f))
              Box(Modifier.fillMaxWidth().height(80.dp).background(Color.Blue))
            }
            else -> Column(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxWidth().height(80.dp).background(Color.Red))
              ListRow(
                name = "Test Alpha",
                line = null,
                onClick = { navigator.replaceTop(Destination.Chats, FakeDetailKey(chatId, "Test Alpha")) },
                avatar = { Avatar(chatId, "Test Alpha", AvatarSize.List) },
                shared = SharedItem.chat(chatId),
              )
            }
          }
        }
      }
    }
  }

  @Test
  fun sharedPushKeepsOtherListMarksAndDetailMetaVisible() = runComposeUiTest {
    val firstId = Uuid.random()
    val secondId = Uuid.random()
    val fadeOutCheckFrames = 3
    val fadeInCheckMillis = 120L
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Library)
      val entries = fakeMarkedListEntries(navigator, firstId, secondId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(400.dp, 800.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    onNodeWithText("First").performClick()
    repeat(fadeOutCheckFrames) { mainClock.advanceTimeByFrame() }
    val otherMarkBounds = onNodeWithTag("other-mark", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(
      onRoot().captureToImage().hasColorIn(otherMarkBounds, ::isBlue),
      "Other row's mark should stay visible while the list fades out",
    )

    mainClock.advanceTimeBy(fadeInCheckMillis)
    val detailMetaBounds = onNodeWithTag("detail-meta", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(
      onRoot().captureToImage().hasColorIn(detailMetaBounds, ::isGreen),
      "Detail header meta should fade in with the screen during the push",
    )
  }

  @Composable
  private fun fakeMarkedListEntries(
    navigator: ShellNavigator,
    firstId: Uuid,
    secondId: Uuid,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    return Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          when (key) {
            is FakeDetailKey -> Column(Modifier.fillMaxSize()) {
              DetailHeader(
                tile = { Avatar(key.id, key.label, AvatarSize.Header) },
                name = PageName.Named(key.label),
                meta = { Box(Modifier.testTag("detail-meta").size(48.dp, 22.dp).background(Color.Green)) },
                shared = SharedItem.lorebook(key.id),
              )
            }
            else -> Column(Modifier.fillMaxSize()) {
              ListRow(
                name = "First",
                line = null,
                onClick = { navigator.replaceTop(Destination.Library, FakeDetailKey(firstId, "First")) },
                avatar = { RowTile(Res.drawable.ic_view_list, ListDensity.Screen) },
                nameMark = { DefaultMark(true) },
                shared = SharedItem.lorebook(firstId),
              )
              ListRow(
                name = "Second",
                line = null,
                onClick = { navigator.replaceTop(Destination.Library, FakeDetailKey(secondId, "Second")) },
                avatar = { RowTile(Res.drawable.ic_view_list, ListDensity.Screen) },
                nameMark = { Box(Modifier.testTag("other-mark").size(48.dp, 22.dp).background(Color.Blue)) },
                shared = SharedItem.lorebook(secondId),
              )
            }
          }
        }
      }
    }
  }

  private fun isRed(color: Color): Boolean = color.red > 0.8f && color.green < 0.2f && color.blue < 0.2f

  private fun isBlue(color: Color): Boolean = color.blue > 0.8f && color.red < 0.2f && color.green < 0.2f

  private fun isGreen(color: Color): Boolean = color.green > 0.7f && color.red < 0.35f && color.blue < 0.35f

  private fun ImageBitmap.hasColor(predicate: (Color) -> Boolean): Boolean =
    hasColorIn(Rect(0f, 0f, width.toFloat(), height.toFloat()), predicate)

  private fun ImageBitmap.hasColorIn(bounds: Rect, predicate: (Color) -> Boolean): Boolean {
    val pixels = toPixelMap()
    val startX = bounds.left.toInt().coerceIn(0, width - 1)
    val endX = bounds.right.toInt().coerceIn(startX, width - 1)
    val startY = bounds.top.toInt().coerceIn(0, height - 1)
    val endY = bounds.bottom.toInt().coerceIn(startY, height - 1)
    for (y in startY..endY step 2) {
      for (x in startX..endX step 2) {
        if (predicate(pixels[x, y])) return true
      }
    }
    return false
  }

  private fun radiusAt(shape: MorphingRoundedShape, side: Float, density: Density): Float {
    val outline = assertIs<Outline.Rounded>(shape.createOutline(Size(side, side), LayoutDirection.Ltr, density))
    return outline.roundRect.topLeftCornerRadius.x
  }

  private fun entry(key: NavKey): NavEntry<NavKey> = NavEntry(key) { Text(key.toString()) }
}
