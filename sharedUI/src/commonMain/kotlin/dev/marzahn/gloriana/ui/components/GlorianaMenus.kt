package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_more_horiz
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val MenuIconSize = 20.dp
private val MenuOutlineWidth = 1.dp
private val MenuDividerWidth = 1.dp
private val MenuDividerPadding = 4.dp
private val MenuVerticalPadding = 8.dp
private val MenuVerticalMargin = 48.dp
private val MenuMaxWidth = 280.dp
private const val MENU_DETAIL_MAX_LINES = 2
internal const val SELECT_MENU_TAG = "select-menu"
internal const val SELECT_CHECK_TAG = "select-check"

internal fun menuBounds(safeWindow: IntRect, margin: IntSize): IntRect {
  val left = safeWindow.left + margin.width
  val top = safeWindow.top + margin.height
  val right = (safeWindow.right - margin.width).coerceAtLeast(left)
  val bottom = (safeWindow.bottom - margin.height).coerceAtLeast(top)
  return IntRect(left, top, right, bottom)
}

internal class MenuPositionProvider(
  private val offset: IntOffset,
  private val bounds: IntRect,
) : DropdownMenuPopupPositionProvider {
  override var transformOrigin: TransformOrigin = TransformOrigin.Center
    private set

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val maxX = (bounds.right - popupContentSize.width).coerceAtLeast(bounds.left)
    val startAligned = if (layoutDirection == LayoutDirection.Ltr) {
      anchorBounds.left + offset.x
    } else {
      anchorBounds.right - offset.x - popupContentSize.width
    }
    val endAligned = if (layoutDirection == LayoutDirection.Ltr) {
      anchorBounds.right + offset.x - popupContentSize.width
    } else {
      anchorBounds.left - offset.x
    }
    val x = fitOrClamp(startAligned, endAligned, bounds.left, maxX)

    val maxY = (bounds.bottom - popupContentSize.height).coerceAtLeast(bounds.top)
    val belowAnchor = anchorBounds.bottom + offset.y
    val aboveAnchor = anchorBounds.top + offset.y - popupContentSize.height
    val y = fitOrClamp(belowAnchor, aboveAnchor, bounds.top, maxY)

    val menuRect = IntRect(x, y, x + popupContentSize.width, y + popupContentSize.height)
    transformOrigin = menuTransformOrigin(anchorBounds, menuRect)
    return IntOffset(x, y)
  }

  private fun fitOrClamp(preferred: Int, fallback: Int, min: Int, max: Int): Int = when {
    preferred in min..max -> preferred
    fallback in min..max -> fallback
    else -> preferred.coerceIn(min, max)
  }

  private fun menuTransformOrigin(anchorBounds: IntRect, menuRect: IntRect): TransformOrigin {
    val pivotX = when {
      menuRect.left >= anchorBounds.right -> 0f
      menuRect.right <= anchorBounds.left -> 1f
      menuRect.width == 0 -> 0f
      else -> {
        val overlapCenter = (maxOf(anchorBounds.left, menuRect.left) + minOf(anchorBounds.right, menuRect.right)) / 2
        (overlapCenter - menuRect.left).toFloat() / menuRect.width
      }
    }
    val pivotY = when {
      menuRect.top >= anchorBounds.bottom -> 0f
      menuRect.bottom <= anchorBounds.top -> 1f
      menuRect.height == 0 -> 0f
      else -> {
        val overlapCenter = (maxOf(anchorBounds.top, menuRect.top) + minOf(anchorBounds.bottom, menuRect.bottom)) / 2
        (overlapCenter - menuRect.top).toFloat() / menuRect.height
      }
    }
    return TransformOrigin(pivotX, pivotY)
  }
}

@Composable
@ReadOnlyComposable
private fun menuOutline() = BorderStroke(MenuOutlineWidth, GlorianaTheme.colors.borderStrong)

enum class MenuItemTone {
  Normal,
  Selected,
  Danger,
}

class MenuItem(
  val label: String,
  val icon: DrawableResource,
  val onClick: () -> Unit,
  val enabled: Boolean = true,
  val detail: String? = null,
  val tone: MenuItemTone = MenuItemTone.Normal,
)

class MenuGroup(val items: List<MenuItem>)

@Composable
fun deleteMenuItem(enabled: Boolean = true, detail: String? = null, onClick: () -> Unit): MenuItem = MenuItem(
  label = stringResource(Res.string.delete),
  icon = Res.drawable.ic_delete,
  onClick = onClick,
  enabled = enabled,
  detail = detail,
  tone = MenuItemTone.Danger,
)

@Composable
fun GlorianaMoreMenu(contentDescription: String, items: List<MenuItem>, modifier: Modifier = Modifier) {
  var open by rememberSaveable { mutableStateOf(false) }
  Box(modifier) {
    GlorianaIconButton(Res.drawable.ic_more_horiz, contentDescription, { open = true })
    GlorianaMenu(open, { open = false }, items)
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlorianaMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  offset: DpOffset = DpOffset.Zero,
  properties: PopupProperties = PopupProperties(focusable = true),
  safeArea: WindowInsets = ShellInsets.systemSafeArea,
  content: @Composable ColumnScope.() -> Unit,
) {
  val density = LocalDensity.current
  val layoutDirection = LocalLayoutDirection.current
  val window = LocalWindowInfo.current.containerSize
  val safeWindow = IntRect(
    left = safeArea.getLeft(density, layoutDirection),
    top = safeArea.getTop(density),
    right = window.width - safeArea.getRight(density, layoutDirection),
    bottom = window.height - safeArea.getBottom(density),
  )
  val margin = with(density) { IntSize(GlorianaTheme.gutter.roundToPx(), MenuVerticalMargin.roundToPx()) }
  val bounds = menuBounds(safeWindow, margin)
  val offsetPx = with(density) { IntOffset(offset.x.roundToPx(), offset.y.roundToPx()) }
  val positionProvider = remember(offsetPx, bounds) { MenuPositionProvider(offsetPx, bounds) }
  val maxWidth = with(density) { bounds.width.toDp() }.coerceAtMost(MenuMaxWidth)
  val maxHeight = with(density) { bounds.height.toDp() }
  val scrollState = rememberScrollState()
  DropdownMenuPopup(
    expanded = expanded,
    onDismissRequest = onDismiss,
    popupPositionProvider = positionProvider,
    properties = properties,
  ) {
    Surface(
      modifier = modifier.widthIn(max = maxWidth).heightIn(max = maxHeight),
      shape = MenuDefaults.shape,
      color = GlorianaTheme.colors.raised,
      shadowElevation = GlorianaTheme.shadows.popupElevation,
      border = menuOutline(),
    ) {
      Column(
        modifier = Modifier
          .padding(vertical = MenuVerticalPadding)
          .width(IntrinsicSize.Max)
          .verticalScroll(scrollState),
        content = content,
      )
    }
  }
}

@Composable
fun GlorianaMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  items: List<MenuItem>,
  modifier: Modifier = Modifier,
  offset: DpOffset = DpOffset.Zero,
  header: String? = null,
) = GlorianaGroupedMenu(expanded, onDismiss, listOf(MenuGroup(items)), modifier, offset, header)

@Composable
fun GlorianaGroupedMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  groups: List<MenuGroup>,
  modifier: Modifier = Modifier,
  offset: DpOffset = DpOffset.Zero,
  header: String? = null,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val visibleGroups = groups.map { it.items }.filter { it.isNotEmpty() }
  GlorianaMenu(expanded = expanded, onDismiss = onDismiss, modifier = modifier, offset = offset) {
    if (header != null) {
      Text(
        header,
        Modifier.padding(horizontal = spacing.s12, vertical = spacing.s8),
        style = GlorianaTheme.type.material.labelMedium,
        color = colors.textSubtle,
      )
    }
    visibleGroups.forEachIndexed { index, group ->
      if (index > 0) {
        HorizontalDivider(
          Modifier.padding(vertical = MenuDividerPadding),
          thickness = MenuDividerWidth,
          color = colors.borderSubtle,
        )
      }
      group.forEach { item -> MenuEntryRow(item, onDismiss) }
    }
  }
}

@Composable
private fun MenuEntryRow(item: MenuItem, onDismiss: () -> Unit) {
  val colors = GlorianaTheme.colors
  val labelColor = if (item.tone == MenuItemTone.Danger) colors.dangerText else colors.text
  val iconColor = when (item.tone) {
    MenuItemTone.Normal -> colors.textMuted
    MenuItemTone.Selected -> colors.accentText
    MenuItemTone.Danger -> colors.dangerText
  }
  DropdownMenuItem(
    text = {
      Column {
        Text(item.label, style = GlorianaTheme.type.material.bodyLarge)
        item.detail?.let {
          Text(
            it,
            style = GlorianaTheme.type.material.bodySmall,
            color = colors.textSubtle,
            maxLines = MENU_DETAIL_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    },
    onClick = {
      onDismiss()
      item.onClick()
    },
    enabled = item.enabled,
    leadingIcon = { Icon(painterResource(item.icon), null, Modifier.size(MenuIconSize)) },
    colors = MenuDefaults.itemColors(
      textColor = labelColor,
      leadingIconColor = iconColor,
      disabledTextColor = labelColor.disabled(),
      disabledLeadingIconColor = iconColor.disabled(),
    ),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> GlorianaDropdownField(
  selected: T?,
  options: List<T>,
  label: @Composable (T) -> String,
  onSelect: (T) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  error: String? = null,
  enabled: Boolean = true,
  detail: (@Composable (T) -> String)? = null,
  fieldLabel: String? = null,
  loading: Boolean = false,
) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  val colors = GlorianaTheme.colors
  val canPick = enabled && !loading && options.isNotEmpty()
  val arrowTint = if (error != null) colors.dangerText else colors.textSubtle.disabledUnless(canPick)
  ExposedDropdownMenuBox(expanded && canPick, { expanded = it && canPick }, modifier) {
    GlorianaTextField(
      value = selected?.let { label(it) }.orEmpty(),
      onValueChange = {},
      modifier = Modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = ElizabethTokens.targetTouch)
        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, canPick),
      enabled = canPick,
      readOnly = true,
      placeholder = placeholder,
      error = error,
      trailing = { Icon(painterResource(Res.drawable.ic_arrow_drop_down), null, tint = arrowTint) },
      label = fieldLabel,
    )
    ExposedDropdownMenu(
      expanded && canPick,
      { expanded = false },
      modifier = Modifier.testTag(SELECT_MENU_TAG),
      containerColor = colors.raised,
      shadowElevation = GlorianaTheme.shadows.popupElevation,
      border = menuOutline(),
    ) {
      options.forEach { option ->
        SelectMenuOption(
          label = label(option),
          detail = detail?.let { it(option) },
          isSelected = option == selected,
          onClick = {
            expanded = false
            onSelect(option)
          },
        )
      }
    }
  }
}

@Composable
private fun SelectMenuOption(
  label: String,
  detail: String?,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val itemInteraction = remember { MutableInteractionSource() }
  DropdownMenuItem(
    text = {
      Column {
        Text(label, style = GlorianaTheme.type.material.bodyLarge)
        detail?.let { Text(it, style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle) }
      }
    },
    onClick = onClick,
    modifier = Modifier
      .background(if (isSelected) colors.accentSoft else Color.Transparent)
      .indication(itemInteraction, GlorianaIndication(RectangleShape, GlorianaIndication.Feedback.LayerOnly))
      .semantics { this.selected = isSelected },
    trailingIcon = if (isSelected) {
      {
        Icon(
          painterResource(Res.drawable.ic_check_20),
          null,
          Modifier.size(MenuIconSize).testTag(SELECT_CHECK_TAG),
          tint = colors.accentText,
        )
      }
    } else {
      null
    },
    colors = MenuDefaults.itemColors(
      textColor = if (isSelected) colors.accentText else colors.text,
      trailingIconColor = colors.accentText,
    ),
    interactionSource = itemInteraction,
  )
}
