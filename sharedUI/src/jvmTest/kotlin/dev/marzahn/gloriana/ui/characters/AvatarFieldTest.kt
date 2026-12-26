package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.AvatarField
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_hint
import dev.marzahn.gloriana.ui.resources.avatar_removed
import dev.marzahn.gloriana.ui.resources.choose_image
import dev.marzahn.gloriana.ui.resources.remove_avatar
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val PhoneWidth = 360.dp
private val PanelHorizontalInset = 32.dp
private val PanelContentWidth = PhoneWidth - PanelHorizontalInset * 2

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class AvatarFieldTest {
  @Test
  fun removeIsIconOnlyPresentOnlyWithAvatarAndKeepsChooseOnOneRowAt360Dp() = runComposeUiTest {
    var hasAvatar by mutableStateOf(false)
    showAvatarField(hasAvatarProvider = { hasAvatar }, onRemove = { hasAvatar = false })

    val chooseText = runBlocking { getString(Res.string.choose_image) }
    val removeDescription = runBlocking { getString(Res.string.remove_avatar) }
    val choose = hasText(chooseText) and hasClickAction()
    val remove = hasContentDescription(removeDescription) and hasClickAction()

    val chooseWithoutAvatar = onNode(choose).getBoundsInRoot()
    assertTrue(onAllNodes(remove).fetchSemanticsNodes().isEmpty())

    hasAvatar = true
    waitForIdle()

    val chooseNode = onNode(choose)
    val chooseWithAvatar = chooseNode.getBoundsInRoot()
    val removeNode = onNode(remove)
    val removeBounds = removeNode.getBoundsInRoot()
    val removeText = removeNode.fetchSemanticsNode().config
      .getOrElseNullable(SemanticsProperties.Text) { null }
      .orEmpty()
    assertTrue(removeText.isEmpty())
    assertEquals(chooseWithoutAvatar.left, chooseWithAvatar.left)
    assertEquals(chooseWithoutAvatar.right, chooseWithAvatar.right)
    assertTrue(chooseWithAvatar.top < removeBounds.bottom && removeBounds.top < chooseWithAvatar.bottom)
    assertTrue(removeBounds.left > chooseWithAvatar.right)
    assertSingleUntruncatedLine(chooseText)
  }

  @Test
  fun stacksAt360DpWhenFontScaleIs200Percent() = runComposeUiTest {
    showAvatarField(hasAvatarProvider = { true }, onRemove = {}, fontScale = 2f)

    val chooseText = runBlocking { getString(Res.string.choose_image) }
    val removeDescription = runBlocking { getString(Res.string.remove_avatar) }
    val chooseNode = onNode(hasText(chooseText) and hasClickAction())
    val chooseBounds = chooseNode.getBoundsInRoot()
    val removeBounds = onNode(hasContentDescription(removeDescription) and hasClickAction()).getBoundsInRoot()

    assertTrue(chooseBounds.top > removeBounds.bottom)
    assertEquals(PanelHorizontalInset, chooseBounds.left)
    assertEquals(PanelContentWidth, chooseBounds.width)
    val tileRight = PanelHorizontalInset + AvatarSize.Header.side
    assertTrue(removeBounds.left >= tileRight, "Remove $removeBounds overlaps the avatar ending at $tileRight")
    assertSingleUntruncatedLine(chooseText)
  }

  @Test
  fun removingMovesFocusToChooseAndAnnouncesPolitely() = runComposeUiTest {
    var hasAvatar by mutableStateOf(true)
    showAvatarField(hasAvatarProvider = { hasAvatar }, onRemove = { hasAvatar = false })

    val chooseText = runBlocking { getString(Res.string.choose_image) }
    val removeDescription = runBlocking { getString(Res.string.remove_avatar) }
    val removedAnnouncement = runBlocking { getString(Res.string.avatar_removed) }
    val choose = hasText(chooseText) and hasClickAction()
    val remove = hasContentDescription(removeDescription) and hasClickAction()
    val politeAnnouncement = hasContentDescription(removedAnnouncement) and
      SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    assertTrue(onAllNodes(politeAnnouncement).fetchSemanticsNodes().isEmpty())

    onNode(remove).performClick()
    waitForIdle()

    assertTrue(onAllNodes(remove).fetchSemanticsNodes().isEmpty())
    onNode(choose).assertIsFocused()
    assertEquals(1, onAllNodes(politeAnnouncement).fetchSemanticsNodes().size)
  }

  @Test
  fun chooseImageAddRowUsesInlineSmallHeight() = runComposeUiTest {
    showAvatarField(hasAvatarProvider = { false }, onRemove = {})
    val chooseText = runBlocking { getString(Res.string.choose_image) }
    onNode(hasText(chooseText) and hasClickAction())
      .assertHeightIsEqualTo(ElizabethTokens.targetDense + ElizabethTokens.space8)
  }

  private fun ComposeUiTest.assertSingleUntruncatedLine(text: String) {
    val layout = textLayoutOf(text)
    assertEquals(1, layout.lineCount)
    assertFalse(layout.isLineEllipsized(0))
    assertEquals(text.length, layout.getLineEnd(0, visibleEnd = true))
    assertTrue(layout.getLineRight(0) <= layout.size.width.toFloat())
  }

  private fun ComposeUiTest.showAvatarField(
    hasAvatarProvider: () -> Boolean,
    onRemove: () -> Unit,
    fontScale: Float = 1f,
  ) {
    setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = fontScale)) {
        GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
          Box(Modifier.width(PhoneWidth).padding(horizontal = PanelHorizontalInset)) {
            AvatarField(
              hasAvatar = hasAvatarProvider(),
              hint = stringResource(Res.string.avatar_hint),
              error = null,
              onChoose = {},
              onRemove = onRemove,
            ) {
              PreviewTile()
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PreviewTile() {
  Box(Modifier.size(AvatarSize.Header.side))
}
