package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_favorite
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.resources.in_progress
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.assertContrast
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class GlorianaButtonTest {
  private val label = "label"

  @HeavyUi
  @Test
  fun phoneButtonsKeepRoomForAFingerAroundWhatTheyDraw() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaButton(label, {}, Modifier.testTag(TARGET), kind = ButtonKind.Primary)
      }
    }
    assertRoomForAFingerAroundTheControl()
  }

  private fun ComposeUiTest.assertRoomForAFingerAroundTheControl() {
    val room = onNodeWithTag(TARGET)
      .assertHeightIsAtLeast(PlatformMinimumTouchTarget)
      .assertWidthIsAtLeast(PlatformMinimumTouchTarget)
      .getUnclippedBoundsInRoot()
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    assertTrue(drawn.height < room.height, "the control $drawn draws over all of its target $room")
  }

  @HeavyUi
  @Test
  fun aSpokenLabelIsAllAScreenReaderReadsOfTheButton() = runComposeUiTest {
    var clicked = false
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaButton(label, { clicked = true }, spokenLabel = "spoken")
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().config
    assertEquals(listOf("spoken"), button.getOrNull(SemanticsProperties.ContentDescription))
    assertNull(button.getOrNull(SemanticsProperties.Text))
    assertEquals(label, button.getOrNull(UnheardCopy)?.text)
    assertEquals(Role.Button, button.getOrNull(SemanticsProperties.Role))
    onNode(hasClickAction()).performClick()
    assertTrue(clicked)
  }

  @HeavyUi
  @Test
  fun expandedSmallButtonsHaveNoTouchTargetPadding() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        GlorianaButton(label, {}, Modifier.testTag(TARGET), size = ButtonSize.XS)
      }
    }
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    onNodeWithTag(TARGET).assertHeightIsEqualTo(drawn.height)
  }

  @HeavyUi
  @Test
  fun phoneIconButtonsKeepRoomForAFingerAroundWhatTheyDraw() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconButton(Res.drawable.ic_close, label, {}, Modifier.testTag(TARGET))
      }
    }
    assertRoomForAFingerAroundTheControl()
  }

  @HeavyUi
  @Test
  fun outlinedIconButtonsDrawRoundWithRoomForAFingerOnPhone() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconButton(Res.drawable.ic_close, label, {}, Modifier.testTag(TARGET), kind = IconButtonKind.Outlined)
      }
    }
    assertRoomForAFingerAroundTheControl()
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    assertEquals(drawn.height, drawn.width, "the outline is not round")
  }

  @HeavyScreenshot
  @Test
  fun disabledOutlinedIconButtonsDrawContainerAndBorderWithoutShadow() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconButton(Res.drawable.ic_close, label, {}, enabled = false, kind = IconButtonKind.Outlined)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)

    val centerX = ((button.left + button.right) / 2).toInt()
    val borderY = button.top.toInt()
    val fillY = (button.top + with(density) { 4.dp.toPx() }).toInt()
    val expectedBorder =
      LightLookColors.text.copy(alpha = ElizabethTokens.disabledContainerAlpha).compositeOver(canvas)
    assertColorNear(canvas, pixels[centerX, fillY])
    assertColorNear(expectedBorder, pixels[centerX, borderY])
  }

  @HeavyScreenshot
  @Test
  fun ghostIconButtonsDrawNeitherContainerNorBorderAtRest() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconButton(Res.drawable.ic_close, label, {}, kind = IconButtonKind.Ghost)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)

    val centerX = ((button.left + button.right) / 2).toInt()
    val borderY = button.top.toInt()
    val fillY = (button.top + with(density) { 4.dp.toPx() }).toInt()
    assertEquals(canvas, pixels[centerX, borderY])
    assertEquals(canvas, pixels[centerX, fillY])
  }

  private fun assertColorNear(expected: Color, actual: Color) {
    val tolerance = 0.02f
    assertTrue(
      abs(expected.red - actual.red) <= tolerance &&
        abs(expected.green - actual.green) <= tolerance &&
        abs(expected.blue - actual.blue) <= tolerance,
      "expected $expected near $actual",
    )
  }

  @HeavyScreenshot
  @Test
  fun enabledPrimaryButtonsCastNoShadowInLightMode() =
    assertPrimaryButtonCastsNoShadow(dark = false, canvas = LightLookColors.canvas)

  @HeavyScreenshot
  @Test
  fun enabledPrimaryButtonsCastNoShadowInDarkMode() =
    assertPrimaryButtonCastsNoShadow(dark = true, canvas = DarkLookColors.canvas)

  private fun assertPrimaryButtonCastsNoShadow(dark: Boolean, canvas: Color) = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = dark) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaButton(label, {}, kind = ButtonKind.Primary)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)
  }

  private fun ringPixels(ring: Rect): List<Pair<Int, Int>> {
    val left = ring.left.toInt()
    val top = ring.top.toInt()
    val right = ring.right.toInt()
    val bottom = ring.bottom.toInt()
    val rows = (left..right).flatMap { x -> listOf(x to top, x to bottom) }
    val columns = (top..bottom).flatMap { y -> listOf(left to y, right to y) }
    return rows + columns
  }

  private data class VariantExpectation(
    val kind: ButtonKind,
    val restFill: Color,
    val content: Color,
    val hasContainer: Boolean,
  )

  private fun buttonVariants(canvas: Color) = listOf(
    VariantExpectation(ButtonKind.Primary, LightLookColors.accent, LightLookColors.accentFg, true),
    VariantExpectation(ButtonKind.Tonal, LightLookColors.accentContainer, LightLookColors.onAccentContainer, true),
    VariantExpectation(ButtonKind.Secondary, canvas, LightLookColors.text, false),
    VariantExpectation(ButtonKind.Ghost, canvas, LightLookColors.text, false),
    VariantExpectation(ButtonKind.Inverse, LightLookColors.inverse, LightLookColors.inverseFg, true),
    VariantExpectation(ButtonKind.Danger, LightLookColors.danger, LightLookColors.onDanger, true),
    VariantExpectation(
      ButtonKind.DangerTonal,
      LightLookColors.dangerContainer,
      LightLookColors.onDangerContainer,
      true,
    ),
  )

  @HeavyScreenshot
  @Test
  fun allButtonVariantsShowCatalogueRestHoverPressedDisabledAndSizes() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var kind by mutableStateOf(ButtonKind.Primary)
    var size by mutableStateOf(ButtonSize.S)
    var enabled by mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          val buttonIcon = if (kind == ButtonKind.Primary) Res.drawable.ic_add else null
          GlorianaButton(label, {}, kind = kind, size = size, icon = buttonIcon, enabled = enabled)
        }
      }
    }
    val disabledContainer = LightLookColors.text
      .copy(alpha = ElizabethTokens.disabledContainerAlpha)
      .compositeOver(canvas)
    fun sampleFill(): Color {
      val bounds = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
      val pixels = onRoot().captureToImage().toPixelMap()
      return pixels[((bounds.left + bounds.right) / 2).toInt(), (bounds.top + with(density) { 2.dp.toPx() }).toInt()]
    }

    val sizes = listOf(ButtonSize.XS, ButtonSize.S, ButtonSize.M)
    buttonVariants(canvas).forEach { expected ->
      kind = expected.kind
      enabled = true
      sizes.forEach { candidateSize ->
        size = candidateSize
        mainClock.advanceTimeBy(500)
        assertColorNear(expected.restFill, sampleFill())
      }
      size = ButtonSize.S
      mainClock.advanceTimeBy(500)
      val node = onNode(hasClickAction())
      node.performMouseInput { enter(center) }
      mainClock.advanceTimeBy(500)
      val hoverFill = expected.content.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(expected.restFill)
      assertColorNear(hoverFill, sampleFill())
      node.performMouseInput { press() }
      mainClock.advanceTimeBy(500)
      val pressFill = expected.content.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(expected.restFill)
      assertColorNear(pressFill, sampleFill())
      node.performMouseInput {
        release()
        exit()
      }
      enabled = false
      mainClock.advanceTimeBy(500)
      assertColorNear(if (expected.hasContainer) disabledContainer else canvas, sampleFill())
    }

    enabled = true
    kind = ButtonKind.Tonal
    val heights = sizes.map { candidateSize ->
      size = candidateSize
      waitForIdle()
      onNode(hasClickAction()).getBoundsInRoot().height.also { assertEquals(candidateSize.minHeight, it) }
    }
    assertTrue(heights[0] < heights[1] && heights[1] < heights[2])
  }

  @HeavyScreenshot
  @Test
  fun filledAndOutlinedIconButtonsShowCatalogueRestColors() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var kind by mutableStateOf(IconButtonKind.Filled)
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconButton(Res.drawable.ic_close, label, {}, kind = kind)
        }
      }
    }
    fun capture(): PixelMap = onRoot().captureToImage().toPixelMap()
    val bounds = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val centerX = ((bounds.left + bounds.right) / 2).toInt()
    val topFillY = (bounds.top + with(density) { 4.dp.toPx() }).toInt()

    mainClock.advanceTimeBy(500)
    assertColorNear(LightLookColors.accent, capture()[centerX, topFillY])

    kind = IconButtonKind.Outlined
    mainClock.advanceTimeBy(500)
    val outlinedPixels = capture()
    assertColorNear(canvas, outlinedPixels[centerX, topFillY])
    assertColorNear(LightLookColors.borderStrong, outlinedPixels[centerX, bounds.top.toInt()])
  }

  @HeavyScreenshot
  @Test
  fun buttonFocusDisabledAndBusyStatesFollowCatalogue() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var kind by mutableStateOf(ButtonKind.Inverse)
    var enabled by mutableStateOf(true)
    var running by mutableStateOf(false)
    var clicks = 0
    lateinit var focusManager: FocusManager
    lateinit var inputModeManager: InputModeManager
    setContent {
      focusManager = LocalFocusManager.current
      inputModeManager = LocalInputModeManager.current
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaButton(
            label,
            { clicks += 1 },
            kind = kind,
            icon = Res.drawable.ic_add,
            enabled = enabled,
            running = running,
            stateDescription = if (running) "Saving" else null,
          )
        }
      }
    }
    val restWidth = onNode(hasClickAction()).getBoundsInRoot().width
    runOnIdle {
      focusManager.clearFocus(force = true)
      inputModeManager.requestInputMode(InputMode.Keyboard)
    }
    onNode(hasClickAction()).requestFocus()
    waitForIdle()
    val bounds = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val focusedPixels = onRoot().captureToImage().toPixelMap()
    val ringOffset = ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2
    val ringY = (bounds.top - with(density) { ringOffset.toPx() }).toInt()
    assertColorNear(LightLookColors.inverseAccent, focusedPixels[((bounds.left + bounds.right) / 2).toInt(), ringY])

    running = true
    mainClock.advanceTimeBy(500)
    assertEquals(restWidth, onNode(hasClickAction()).getBoundsInRoot().width)
    val busyConfig = onNode(hasClickAction()).fetchSemanticsNode().config
    assertEquals("Saving", busyConfig.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(LiveRegionMode.Polite, busyConfig.getOrNull(SemanticsProperties.LiveRegion))
    onNode(hasClickAction()).performClick()
    assertEquals(0, clicks)

    running = false
    enabled = false
    kind = ButtonKind.Primary
    mainClock.advanceTimeBy(500)
    val disabledPixels = onRoot().captureToImage().toPixelMap()
    val disabledFill = LightLookColors.text.copy(alpha = ElizabethTokens.disabledContainerAlpha).compositeOver(canvas)
    val fillX = (bounds.left + with(density) { 12.dp.toPx() }).toInt()
    val fillY = (bounds.top + with(density) { 4.dp.toPx() }).toInt()
    assertColorNear(disabledFill, disabledPixels[fillX, fillY])
  }

  private data class BusyCase(val kind: ButtonKind, val dark: Boolean, val fill: Color, val content: Color)

  private fun busyCases(dark: Boolean, colors: LookColors) = listOf(
    BusyCase(ButtonKind.Primary, dark, colors.accent, colors.accentFg),
    BusyCase(ButtonKind.Danger, dark, colors.danger, colors.onDanger),
    BusyCase(ButtonKind.Inverse, dark, colors.inverse, colors.inverseFg),
    BusyCase(ButtonKind.Secondary, dark, colors.canvas, colors.text),
  )

  @HeavyScreenshot
  @Test
  fun aBusyButtonShowsTheDotInItsIconsPlaceAndKeepsItsLabelAndWidth() = runComposeUiTest {
    var dark by mutableStateOf(false)
    var kind by mutableStateOf(ButtonKind.Primary)
    var running by mutableStateOf(false)
    var clicks = 0
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = dark, reducedMotion = true) {
        Box(Modifier.background(GlorianaTheme.colors.canvas).padding(24.dp)) {
          GlorianaButton(label, { clicks += 1 }, kind = kind, icon = Res.drawable.ic_add, running = running)
        }
      }
    }
    fun labelBounds() = onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    fun buttonBounds() = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    fun drawnAfterLabel(fill: Color): Pair<PixelMap, IntRange> {
      val pixels = onRoot().captureToImage().toPixelMap()
      val row = buttonBounds().center.y.toInt()
      val inside = labelBounds().right.toInt() + 1 until (buttonBounds().right - with(density) { 2.dp.toPx() }).toInt()
      val drawn = inside.filterNot { x -> pixels[x, row].near(fill) }
      return pixels to drawn.first()..drawn.last()
    }

    val cases = busyCases(dark = false, LightLookColors) + busyCases(dark = true, DarkLookColors)
    cases.forEach { case ->
      val (candidate, inDark, fill, content) = case
      kind = candidate
      dark = inDark
      running = false
      waitForIdle()
      val restLabel = labelBounds()
      val restButton = buttonBounds()
      val (_, icon) = drawnAfterLabel(fill)

      running = true
      waitForIdle()
      assertEquals(restLabel, labelBounds(), "$case: the label moved")
      assertEquals(restButton, buttonBounds(), "$case: the button changed size")
      val (pixels, dot) = drawnAfterLabel(fill)
      val dotCentre = (dot.first + dot.last) / 2
      assertTrue(abs(dotCentre - (icon.first + icon.last) / 2) <= 1, "$case: dot at $dot, icon at $icon")
      val dotColor = pixels[dotCentre, restButton.center.y.toInt()]
      assertColorNear(content, dotColor)
      assertContrast("$case: the dot", dotColor, fill, GRAPHIC_CONTRAST)
      val halo = pixels[dot.last - 1, restButton.center.y.toInt()]
      assertTrue(!halo.near(fill) && !halo.near(content), "$case: halo drawn as $halo")
      val spoken = onNode(hasClickAction()).fetchSemanticsNode().config
      assertEquals(
        runBlocking { getString(Res.string.in_progress) },
        spoken.getOrNull(SemanticsProperties.StateDescription),
      )
      assertEquals(LiveRegionMode.Polite, spoken.getOrNull(SemanticsProperties.LiveRegion))
      onNode(hasClickAction()).performClick()
      assertEquals(0, clicks, "$case: a busy button took a tap")
    }
  }

  @HeavyScreenshot
  @Test
  fun pressingAButtonTightensItsCornersAndReleaseOrCancelSpringsThemBackWithFixedTarget() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var clicks = 0
    lateinit var inputModeManager: InputModeManager
    setContent {
      inputModeManager = LocalInputModeManager.current
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaButton(label, { clicks += 1 }, Modifier.testTag(TARGET), kind = ButtonKind.Primary)
        }
      }
    }
    runOnIdle { inputModeManager.requestInputMode(InputMode.Touch) }
    val targetBefore = onNodeWithTag(TARGET).getBoundsInRoot()
    val bounds = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val cornerX = (bounds.left + with(density) { 4.dp.toPx() }).toInt()
    val cornerY = (bounds.top + with(density) { 4.dp.toPx() }).toInt()
    val center = Offset((bounds.left + bounds.right) / 2, (bounds.top + bounds.bottom) / 2)
    val pressedFill = LightLookColors.accentFg
      .copy(alpha = ElizabethTokens.stateLayerPressed)
      .compositeOver(LightLookColors.accent)

    assertColorNear(canvas, onRoot().captureToImage().toPixelMap()[cornerX, cornerY])

    onRoot().performTouchInput { down(center) }
    mainClock.advanceTimeBy(500)
    assertColorNear(pressedFill, onRoot().captureToImage().toPixelMap()[cornerX, cornerY])
    assertEquals(targetBefore, onNodeWithTag(TARGET).getBoundsInRoot())

    onRoot().performTouchInput { up() }
    mainClock.advanceTimeBy(500)
    assertColorNear(canvas, onRoot().captureToImage().toPixelMap()[cornerX, cornerY])
    assertEquals(1, clicks)

    onRoot().performTouchInput { down(center) }
    mainClock.advanceTimeBy(500)
    assertColorNear(pressedFill, onRoot().captureToImage().toPixelMap()[cornerX, cornerY])
    onRoot().performTouchInput {
      moveTo(Offset(center.x, bounds.bottom + with(density) { 20.dp.toPx() }))
      up()
    }
    mainClock.advanceTimeBy(500)
    assertColorNear(canvas, onRoot().captureToImage().toPixelMap()[cornerX, cornerY])
    assertEquals(1, clicks)
  }

  @HeavyScreenshot
  @Test
  fun iconToggleTonesFillIconSquareCornersWhenOnAndNeverGainAnOutline() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var kind by mutableStateOf(IconButtonKind.Ghost)
    var checked by mutableStateOf(false)
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconToggle(
            icon = Res.drawable.ic_favorite,
            checkedIcon = Res.drawable.ic_favorite_filled,
            contentDescription = label,
            checked = checked,
            onCheckedChange = { checked = it },
            kind = kind,
          )
        }
      }
    }
    fun cornerAndCenter(bounds: Rect): Pair<Color, Color> {
      val pixels = onRoot().captureToImage().toPixelMap()
      val pad = with(density) { 4.dp.toPx() }
      val corner = pixels[(bounds.left + pad).toInt(), (bounds.top + pad).toInt()]
      val topFill = pixels[((bounds.left + bounds.right) / 2).toInt(), (bounds.top + pad).toInt()]
      return corner to topFill
    }

    val bounds = onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
    val centerX = ((bounds.left + bounds.right) / 2).toInt()
    val centerY = ((bounds.top + bounds.bottom) / 2).toInt()

    kind = IconButtonKind.Ghost
    checked = false
    mainClock.advanceTimeBy(500)
    val offCenterPixel = onRoot().captureToImage().toPixelMap()[centerX, centerY]
    assertColorNear(canvas, offCenterPixel)
    checked = true
    mainClock.advanceTimeBy(500)
    val onCenterPixel = onRoot().captureToImage().toPixelMap()[centerX, centerY]
    assertColorNear(LightLookColors.accentText, onCenterPixel)
    val (ghostOnCorner, _) = cornerAndCenter(bounds)
    assertColorNear(canvas, ghostOnCorner)

    listOf(
      Triple(IconButtonKind.Filled, LightLookColors.surface2, LightLookColors.accent),
      Triple(IconButtonKind.Tonal, LightLookColors.surface2, LightLookColors.accentContainer),
      Triple(IconButtonKind.Outlined, canvas, LightLookColors.inverse),
    ).forEach { (tone, offFill, onFill) ->
      kind = tone
      checked = false
      mainClock.advanceTimeBy(500)
      val (offCorner, offTop) = cornerAndCenter(bounds)
      assertColorNear(canvas, offCorner)
      assertColorNear(offFill, offTop)

      checked = true
      mainClock.advanceTimeBy(500)
      val (onCorner, onTop) = cornerAndCenter(bounds)
      assertColorNear(onFill, onCorner)
      assertColorNear(onFill, onTop)
      val edgePixel = onRoot().captureToImage().toPixelMap()[centerX, bounds.top.toInt()]
      assertColorNear(onFill, edgePixel)
    }
  }

  @HeavyUi
  @Test
  fun iconButtonsKeepAccessibleLabelTooltipAndFullTouchTargetAtEveryWidth() = runComposeUiTest {
    var buttonSize by mutableStateOf(ButtonSize.XS)
    var width by mutableStateOf(IconButtonWidth.Narrow)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconButton(
          Res.drawable.ic_close,
          contentDescription = "Dismiss item",
          onClick = {},
          modifier = Modifier.testTag(TARGET),
          size = buttonSize.minHeight,
          width = width,
        )
      }
    }
    listOf(ButtonSize.XS, ButtonSize.S).forEach { candidateSize ->
      buttonSize = candidateSize
      val measuredWidths = listOf(IconButtonWidth.Narrow, IconButtonWidth.Uniform, IconButtonWidth.Wide).map { w ->
        width = w
        waitForIdle()
        val visualBounds = onNode(hasClickAction()).getBoundsInRoot()
        assertEquals(candidateSize.minHeight, visualBounds.height)
        val targetBounds = onNodeWithTag(TARGET).getBoundsInRoot()
        assertTrue(
          targetBounds.width >= ElizabethTokens.targetTouch,
          "width $w at $candidateSize had target width ${targetBounds.width}",
        )
        assertTrue(targetBounds.height >= ElizabethTokens.targetTouch)
        visualBounds.width
      }
      assertEquals(candidateSize.minHeight, measuredWidths[1])
      assertTrue(measuredWidths[0] < measuredWidths[1] && measuredWidths[1] < measuredWidths[2])
    }
    onNodeWithContentDescription("Dismiss item").performMouseInput { enter(center) }
    mainClock.advanceTimeBy(1500)
    onNodeWithText("Dismiss item").assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun iconTogglesKeepTooltipAndFullTouchTargetAtNarrowAndWideWidths() = runComposeUiTest {
    var width by mutableStateOf(IconButtonWidth.Narrow)
    var checked by mutableStateOf(false)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconToggle(
          icon = Res.drawable.ic_favorite,
          checkedIcon = Res.drawable.ic_favorite_filled,
          contentDescription = "Favourite item",
          checked = checked,
          onCheckedChange = { checked = it },
          modifier = Modifier.testTag(TARGET),
          size = ButtonSize.XS.minHeight,
          width = width,
        )
      }
    }
    val widths = listOf(IconButtonWidth.Narrow, IconButtonWidth.Uniform, IconButtonWidth.Wide).map { w ->
      width = w
      waitForIdle()
      val visualBounds = onNodeWithContentDescription("Favourite item").getBoundsInRoot()
      val targetBounds = onNodeWithTag(TARGET).getBoundsInRoot()
      assertTrue(targetBounds.width >= ElizabethTokens.targetTouch)
      assertTrue(targetBounds.height >= ElizabethTokens.targetTouch)
      visualBounds.width
    }
    assertTrue(widths[0] < widths[1] && widths[1] < widths[2])
    onNodeWithContentDescription("Favourite item").performMouseInput { enter(center) }
    mainClock.advanceTimeBy(1500)
    onAllNodesWithText("Favourite item").assertCountEquals(1)
  }

  @HeavyScreenshot
  @Test
  fun addRowShowsCatalogueHeightsAndDisabledSplit() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    var size by mutableStateOf(AddRowSize.S)
    var enabled by mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          AddRow("Add item", {}, size, Modifier.testTag(TARGET), enabled = enabled)
        }
      }
    }
    assertTrue(onNodeWithTag(TARGET).getBoundsInRoot().height >= ElizabethTokens.targetTouch)
    val sHeight = onNode(hasClickAction()).getBoundsInRoot().height
    assertEquals(AddRowSize.S.buttonSize.minHeight, sHeight)
    size = AddRowSize.M
    waitForIdle()
    val mHeight = onNode(hasClickAction()).getBoundsInRoot().height
    assertEquals(AddRowSize.M.buttonSize.minHeight, mHeight)
    assertTrue(sHeight < mHeight)
    enabled = false
    mainClock.advanceTimeBy(500)
    val bounds = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val expectedBorder = LightLookColors.text.copy(alpha = ElizabethTokens.disabledContainerAlpha).compositeOver(canvas)
    val topPixels = (bounds.left.toInt() + 20..bounds.right.toInt() - 20).map { x -> pixels[x, bounds.top.toInt()] }
    val dashSamples = (1 until topPixels.lastIndex)
      .filter { i -> !topPixels[i - 1].near(canvas) && !topPixels[i].near(canvas) && !topPixels[i + 1].near(canvas) }
      .map { topPixels[it] }
    assertTrue(dashSamples.isNotEmpty(), "Expected dashed outline pixels along top edge")
    dashSamples.forEach { sample -> assertColorNear(expectedBorder, sample) }
  }

  private companion object {
    const val TARGET = "target"
  }
}
