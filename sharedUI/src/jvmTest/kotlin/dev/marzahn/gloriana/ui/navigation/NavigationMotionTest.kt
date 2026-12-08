package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import kotlin.test.assertIs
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
    val ft = fadeThrough(motion, reducedMotion = true)
    assertEquals(EnterTransition.None, ft.targetContentEnter)
    assertEquals(ExitTransition.None, ft.initialContentExit)

    val push = PushTransitions(30, LayoutDirection.Ltr, motion, reducedMotion = true)
    listOf(push.forward(), push.backward(), push.scrubbedBackward()).forEach { transform ->
      assertEquals(EnterTransition.None, transform.targetContentEnter)
      assertEquals(ExitTransition.None, transform.initialContentExit)
    }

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
      assertEquals(ExitTransition.None, transform.initialContentExit)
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

  private fun radiusAt(shape: MorphingRoundedShape, side: Float, density: Density): Float {
    val outline = assertIs<Outline.Rounded>(shape.createOutline(Size(side, side), LayoutDirection.Ltr, density))
    return outline.roundRect.topLeftCornerRadius.x
  }

  private fun entry(key: NavKey): NavEntry<NavKey> = NavEntry(key) { Text(key.toString()) }
}
