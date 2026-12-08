package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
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
import dev.marzahn.gloriana.ui.chats.ChatRoute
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
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookFonts
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.LookShapes
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.defaultLookTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private data class FakeDetailKey(
  val id: Uuid,
  val label: String,
  val kind: SharedItemKind = SharedItemKind.Persona,
) : SharedContainerRoute {
  override val sharedContainerKey: String get() = SharedItem(kind, id).containerKey
}

private data class FakeChildKey(val parentId: Uuid, val label: String) : NavKey

@OptIn(ExperimentalTestApi::class)
class NavigationMotionSpecTest {
  private val motion = defaultLookTokens(LookFonts(FontFamily.Default, FontFamily.Default)).motion

  @Test
  fun defaultMotionTokensMatchSpec() {
    assertEquals(150, motion.standard.durationMillis)
    assertEquals(300, motion.enter.durationMillis)
    assertEquals(200, motion.exit.durationMillis)
    assertEquals(300, motion.emphasized.durationMillis)

    val spatialFast = assertIs<SpringSpec<Float>>(motion.spatialFast<Float>())
    assertEquals(0.6f, spatialFast.dampingRatio, 0.001f)
    assertEquals(800f, spatialFast.stiffness, 0.001f)

    val spatial = assertIs<SpringSpec<Float>>(motion.spatial<Float>())
    assertEquals(0.8f, spatial.dampingRatio, 0.001f)
    assertEquals(380f, spatial.stiffness, 0.001f)

    val screen = motion.screen<Float>()
    assertEquals(1.0f, screen.dampingRatio, 0.001f)
    assertEquals(550f, screen.stiffness, 0.001f)

    val effectsFast = assertIs<SpringSpec<Float>>(motion.effectsFast<Float>())
    assertEquals(1.0f, effectsFast.dampingRatio, 0.001f)
    assertEquals(3800f, effectsFast.stiffness, 0.001f)

    val effects = assertIs<SpringSpec<Float>>(motion.effects<Float>())
    assertEquals(1.0f, effects.dampingRatio, 0.001f)
    assertEquals(1600f, effects.stiffness, 0.001f)
  }

  @Test
  fun themeProvidesExpressiveMotionScheme() = runComposeUiTest {
    lateinit var scheme: MotionScheme
    lateinit var themeMotion: LookMotion
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        scheme = MaterialTheme.motionScheme
        themeMotion = GlorianaTheme.motion
      }
    }
    runOnIdle {
      assertSame(themeMotion.scheme, scheme)
      val fastSpatial = assertIs<SpringSpec<Float>>(scheme.fastSpatialSpec<Float>())
      assertEquals(0.6f, fastSpatial.dampingRatio, 0.001f)
      assertEquals(800f, fastSpatial.stiffness, 0.001f)
      val defaultSpatial = assertIs<SpringSpec<Float>>(scheme.defaultSpatialSpec<Float>())
      assertEquals(0.8f, defaultSpatial.dampingRatio, 0.001f)
      assertEquals(380f, defaultSpatial.stiffness, 0.001f)
      val fastEffects = assertIs<SpringSpec<Float>>(scheme.fastEffectsSpec<Float>())
      assertEquals(1.0f, fastEffects.dampingRatio, 0.001f)
      assertEquals(3800f, fastEffects.stiffness, 0.001f)
      val defaultEffects = assertIs<SpringSpec<Float>>(scheme.defaultEffectsSpec<Float>())
      assertEquals(1.0f, defaultEffects.dampingRatio, 0.001f)
      assertEquals(1600f, defaultEffects.stiffness, 0.001f)
    }
  }

  @Test
  fun sharedItemKeysFollowKindIdPartFormat() {
    val id = Uuid.parse("01900000-0000-7000-8000-000000000001")
    assertEquals("chat/$id/container", SharedItem.chat(id).containerKey)
    assertEquals("chat/$id/picture", SharedItem.chat(id).pictureKey)
    assertEquals("chat/$id/name", SharedItem.chat(id).nameKey)
    assertEquals("persona/$id/container", SharedItem.persona(id).containerKey)
    assertEquals("persona/$id/picture", SharedItem.persona(id).pictureKey)
    assertEquals("persona/$id/name", SharedItem.persona(id).nameKey)
    assertEquals("preset/$id/container", SharedItem.preset(id).containerKey)
    assertEquals("preset/$id/picture", SharedItem.preset(id).pictureKey)
    assertEquals("preset/$id/name", SharedItem.preset(id).nameKey)
    assertEquals("lorebook/$id/container", SharedItem.lorebook(id).containerKey)
    assertEquals("lorebook/$id/picture", SharedItem.lorebook(id).pictureKey)
    assertEquals("lorebook/$id/name", SharedItem.lorebook(id).nameKey)
    assertEquals("connection/$id/container", SharedItem.connection(id).containerKey)
    assertEquals("connection/$id/picture", SharedItem.connection(id).pictureKey)
    assertEquals("connection/$id/name", SharedItem.connection(id).nameKey)

    assertEquals("chat/$id/container", ChatRoute(id).sharedContainerKey)
    assertEquals("persona/$id/container", PersonaRoute.Saved(id).sharedContainerKey)
    assertEquals("preset/$id/container", PresetRoute(id).sharedContainerKey)
    assertEquals("lorebook/$id/container", LorebookRoute(id).sharedContainerKey)
    assertEquals("connection/$id/container", ConnectionRoute.Saved(id).sharedContainerKey)
  }

  @Test
  fun containerCornerShapeInterpolatesRadiusByHeight() {
    val density = Density(1f)
    val shape = ContainerCornerShape(rowHeight = 72.dp, pageHeightPx = 872f, rowRadius = 10.dp)

    val atRow = assertIs<Outline.Rounded>(shape.createOutline(Size(400f, 72f), LayoutDirection.Ltr, density))
    assertEquals(10f, atRow.roundRect.topLeftCornerRadius.x, 0.01f)

    val atMid = assertIs<Outline.Rounded>(shape.createOutline(Size(400f, 472f), LayoutDirection.Ltr, density))
    assertEquals(5f, atMid.roundRect.topLeftCornerRadius.x, 0.01f)

    assertIs<Outline.Rectangle>(shape.createOutline(Size(400f, 872f), LayoutDirection.Ltr, density))

    val degenerate = ContainerCornerShape(rowHeight = 72.dp, pageHeightPx = 72f, rowRadius = 10.dp)
    assertIs<Outline.Rectangle>(degenerate.createOutline(Size(400f, 72f), LayoutDirection.Ltr, density))
  }

  @Test
  fun screenInsetsAttachesContainerMetadataOnlyToSharedContainerRoutesWhenEnabled() {
    val rootKey = Destination.Library.root
    val containerKey = FakeDetailKey(Uuid.random(), "Aria")
    val childKey = FakeChildKey(Uuid.random(), "Child")
    val keyed = listOf(
      KeyedEntry(rootKey, entry(rootKey)),
      KeyedEntry(containerKey, entry(containerKey)),
      KeyedEntry(childKey, entry(childKey)),
    )
    val insets = ScreenInsets(WindowInsets(0), WindowInsets(0))

    val enabled = insets.around(keyed, containerTransitions = true)
    assertTrue(ContainerEntryMetadata.keys.none { it in enabled[0].metadata })
    assertTrue(ContainerEntryMetadata.keys.all { it in enabled[1].metadata })
    assertEquals(3, ContainerEntryMetadata.size)
    assertTrue(ContainerEntryMetadata.keys.none { it in enabled[2].metadata })

    val disabled = insets.around(keyed, containerTransitions = false)
    disabled.forEach { decorated ->
      assertTrue(ContainerEntryMetadata.keys.none { it in decorated.metadata })
    }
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
    val switch = fadeAndScale(motion, reducedMotion = true)
    assertEquals(EnterTransition.None, switch.targetContentEnter)
    assertEquals(instantExit, switch.initialContentExit)

    assertEquals(EnterTransition.None, barEnter(motion, reducedMotion = true))
    assertEquals(ExitTransition.None, barExit(motion, reducedMotion = true))

    val push = PushTransitions(LayoutDirection.Ltr, motion, reducedMotion = true)
    listOf(push.forward(), push.backward()).forEach { transform ->
      assertEquals(EnterTransition.None, transform.targetContentEnter)
      assertEquals(instantExit, transform.initialContentExit)
    }
    val scrubbed = push.scrubbedBackward()
    assertEquals(EnterTransition.None, scrubbed.targetContentEnter)
    assertEquals(ExitTransition.None, scrubbed.initialContentExit)
    assertEquals(-1f, scrubbed.targetContentZIndex)

    val pane = DetailPaneTransitions(push, risePx = 24, motion = motion, reducedMotion = true)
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
  fun pushTransitionsKeepLeavingScreenAboveOnBackAndScrub() {
    val push = PushTransitions(LayoutDirection.Ltr, motion, reducedMotion = false)
    assertNotEquals(noMotion(), push.forward())
    assertEquals(-1f, push.backward().targetContentZIndex)
    assertEquals(-1f, push.scrubbedBackward().targetContentZIndex)
  }

  @Test
  fun detailPaneDistinguishesPushBackAndItemSwitch() {
    val push = PushTransitions(LayoutDirection.Ltr, motion, reducedMotion = false)
    val pane = DetailPaneTransitions(push, risePx = 24, motion = motion, reducedMotion = false)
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

  private fun radiusAt(shape: MorphingRoundedShape, side: Float, density: Density): Float {
    val outline = assertIs<Outline.Rounded>(shape.createOutline(Size(side, side), LayoutDirection.Ltr, density))
    return outline.roundRect.topLeftCornerRadius.x
  }

  private fun entry(key: NavKey): NavEntry<NavKey> = NavEntry(key) { Text(key.toString()) }
}

@OptIn(ExperimentalTestApi::class)
class NavigationMotionTest {
  @Test
  fun nonContainerPushSlidesFullWidthInAndQuarterOutOnScreenSpring() = runComposeUiTest {
    val childId = Uuid.random()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Settings)
      val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
      val entries = Destination.entries.associateWith { destination ->
        rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
          NavEntry(key, contentKey = key.toString()) {
            when (key) {
              is FakeChildKey -> Box(Modifier.fillMaxSize().testTag("slide-in").background(Color.Blue))
              else -> Box(Modifier.fillMaxSize().testTag("slide-out").background(Color.Red))
            }
          }
        }
      }
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(400.dp, 600.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    runOnIdle { navigator.push(FakeChildKey(childId, "Child"), Destination.Settings) }
    mainClock.advanceTimeBy(64L)
    val enteringX = onNodeWithTag("slide-in").fetchSemanticsNode().positionInRoot.x
    val exitingX = onNodeWithTag("slide-out").fetchSemanticsNode().positionInRoot.x
    assertTrue(enteringX > 0f && enteringX < 400f, "Entering screen should slide in from end ($enteringX)")
    assertTrue(exitingX < 0f && exitingX >= -100f, "Exiting screen should slide a quarter toward start ($exitingX)")
    assertEquals(-(400f - enteringX) / 4f, exitingX, 2f)

    mainClock.advanceTimeBy(600L)
    assertEquals(0f, onNodeWithTag("slide-in").fetchSemanticsNode().positionInRoot.x, 0.5f)
  }

  @Test
  fun compactBarAnimatesOutOnPushAndBackInOnPop() = runComposeUiTest {
    val childId = Uuid.random()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = fakeChatEntries(navigator, childId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(300.dp, 600.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    val barAtRootTop = onNodeWithText("Library").fetchSemanticsNode().boundsInRoot.top
    runOnIdle { navigator.push(FakeChildKey(childId, "Child"), Destination.Chats) }
    mainClock.advanceTimeBy(64L)
    val barMidExitTop = onNodeWithText("Library").fetchSemanticsNode().boundsInRoot.top
    assertTrue(barMidExitTop > barAtRootTop, "Bar should slide down during push ($barMidExitTop vs $barAtRootTop)")

    mainClock.advanceTimeBy(600L)
    onNodeWithText("Library").assertDoesNotExist()

    runOnIdle { navigator.pop(Destination.Chats) }
    mainClock.advanceTimeBy(64L)
    val barMidEnterTop = onNodeWithText("Library").fetchSemanticsNode().boundsInRoot.top
    assertTrue(barMidEnterTop > barAtRootTop, "Bar should slide up during Back ($barMidEnterTop vs $barAtRootTop)")

    mainClock.advanceTimeBy(600L)
    assertEquals(barAtRootTop, onNodeWithText("Library").fetchSemanticsNode().boundsInRoot.top, 1f)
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
    mainClock.advanceTimeBy(250L)
    mainClock.advanceTimeBy(400L)
    assertEquals(2, navigator.stack(Destination.Library).size)
    assertEquals(1, detailEntries)
    onNodeWithTag("detail-Aria").assertIsDisplayed()

    runOnIdle { navigator.pop(Destination.Library) }
    mainClock.advanceTimeBy(250L)
    mainClock.advanceTimeBy(400L)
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
  fun containerTransformClipsPageContentDuringBack() = runComposeUiTest {
    val chatId = Uuid.random()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = fakeContainerClipEntries(navigator, chatId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(300.dp, 600.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    onNodeWithText("Clip Test").performClick()
    mainClock.advanceTimeBy(700L)
    val bottomRegion = Rect(20f, 500f, 280f, 580f)
    assertTrue(
      onRoot().captureToImage().hasColorIn(bottomRegion, ::isGreen),
      "Page bottom should be shown once push settles",
    )

    runOnIdle { navigator.pop(Destination.Chats) }
    mainClock.advanceTimeBy(120L)
    val midBack = onRoot().captureToImage()
    assertFalse(
      midBack.hasColorIn(bottomRegion, ::isGreen),
      "Page content outside the shrinking container must be clipped during Back",
    )
    assertTrue(
      midBack.hasColorIn(bottomRegion, ::isBlue),
      "List content below the shrinking container should be visible during Back",
    )

    mainClock.advanceTimeBy(700L)
    assertEquals(1, navigator.stack(Destination.Chats).size)
  }

  @Test
  fun partnerlessContainerPageFadesInAndOutWithoutCrashing() = runComposeUiTest {
    val rowId = Uuid.random()
    val otherId = Uuid.random()
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = fakeContainerClipEntries(navigator, rowId)
      GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
        WithoutSystemBars {
          Box(Modifier.size(300.dp, 600.dp)) {
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }

    mainClock.autoAdvance = false
    runOnIdle { navigator.replaceTop(Destination.Chats, FakeDetailKey(otherId, "Offscreen", SharedItemKind.Chat)) }
    mainClock.advanceTimeBy(400L)
    val bottomRegion = Rect(20f, 500f, 280f, 580f)
    assertTrue(
      onRoot().captureToImage().hasColorIn(bottomRegion, ::isGreen),
      "Partner-less page should fade in over the list",
    )

    runOnIdle { navigator.pop(Destination.Chats) }
    mainClock.advanceTimeBy(400L)
    assertTrue(
      onRoot().captureToImage().hasColorIn(bottomRegion, ::isBlue),
      "List should remain visible after partner-less page fades out",
    )
  }

  @Composable
  private fun fakeContainerClipEntries(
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
              Box(Modifier.fillMaxWidth().height(120.dp).background(Color.Green))
            }
            else -> Column(Modifier.fillMaxSize()) {
              ListRow(
                name = "Clip Test",
                line = null,
                onClick = {
                  navigator.replaceTop(Destination.Chats, FakeDetailKey(chatId, "Clip Test", SharedItemKind.Chat))
                },
                avatar = { Avatar(chatId, "Clip Test", AvatarSize.List) },
                shared = SharedItem.chat(chatId),
              )
              Spacer(Modifier.weight(1f))
              Box(Modifier.fillMaxWidth().height(120.dp).background(Color.Blue))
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
    val fadeOutCheckFrames = 2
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
      "Other row's mark should stay visible on the still list early in the push",
    )

    mainClock.advanceTimeBy(fadeInCheckMillis)
    val detailMetaBounds = onNodeWithTag("detail-meta", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(
      onRoot().captureToImage().hasColorIn(detailMetaBounds, ::isGreen),
      "Detail header meta should fade in with the page during the push",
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
                onClick = {
                  navigator.replaceTop(Destination.Library, FakeDetailKey(firstId, "First", SharedItemKind.Lorebook))
                },
                avatar = { RowTile(Res.drawable.ic_view_list, ListDensity.Screen) },
                nameMark = { DefaultMark(true) },
                shared = SharedItem.lorebook(firstId),
              )
              Spacer(Modifier.weight(1f))
              ListRow(
                name = "Second",
                line = null,
                onClick = {
                  navigator.replaceTop(Destination.Library, FakeDetailKey(secondId, "Second", SharedItemKind.Lorebook))
                },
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
}
