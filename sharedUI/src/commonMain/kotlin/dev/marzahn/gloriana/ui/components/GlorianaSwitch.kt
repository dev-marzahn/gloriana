package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.LookStates
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.focusRing
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

internal data class ChoicePalette(
  val fill: Color,
  val border: Color,
  val mark: Color,
  val halo: Color,
  val icon: Color = Color.Unspecified,
)

internal enum class ChoiceKind {
  Switch {
    override fun disabled(colors: LookColors, states: LookStates, selected: Boolean, halo: Color): ChoicePalette {
      val track = colors.text.copy(alpha = states.disabledContainerAlpha)
      val mark = colors.text.copy(alpha = states.disabledAlpha)
      return ChoicePalette(
        fill = if (selected) track else Color.Transparent,
        border = if (selected) Color.Transparent else track,
        mark = if (selected) colors.raised else mark,
        halo = halo,
        icon = if (selected) mark else colors.raised,
      )
    }

    override fun enabled(colors: LookColors, selected: Boolean, invalid: Boolean, halo: Color): ChoicePalette =
      ChoicePalette(
        fill = if (selected) colors.accent else colors.surface2,
        border = if (selected) Color.Transparent else colors.textSubtle,
        mark = if (selected) colors.accentFg else colors.textSubtle,
        halo = halo,
        icon = if (selected) colors.accent else colors.surface2,
      )
  },
  Checkbox {
    override fun disabled(colors: LookColors, states: LookStates, selected: Boolean, halo: Color): ChoicePalette {
      val mark = colors.text.copy(alpha = states.disabledAlpha)
      return ChoicePalette(
        fill = if (selected) mark else Color.Transparent,
        border = if (selected) Color.Transparent else mark,
        mark = colors.raised,
        halo = halo,
      )
    }

    override fun enabled(colors: LookColors, selected: Boolean, invalid: Boolean, halo: Color): ChoicePalette {
      val activeAccent = if (invalid) colors.danger else colors.accent
      return ChoicePalette(
        fill = if (selected) activeAccent else colors.surface2,
        border = if (selected) Color.Transparent else if (invalid) colors.dangerText else colors.textMuted,
        mark = if (invalid) colors.onDanger else colors.accentFg,
        halo = halo,
      )
    }
  },
  Radio {
    override fun disabled(colors: LookColors, states: LookStates, selected: Boolean, halo: Color): ChoicePalette {
      val mark = colors.text.copy(alpha = states.disabledAlpha)
      return ChoicePalette(fill = Color.Transparent, border = mark, mark = mark, halo = halo)
    }

    override fun enabled(colors: LookColors, selected: Boolean, invalid: Boolean, halo: Color): ChoicePalette =
      ChoicePalette(
        fill = colors.surface2,
        border = if (selected) colors.accent else colors.textMuted,
        mark = colors.accent,
        halo = halo,
      )
  },
  ;

  protected abstract fun disabled(
    colors: LookColors,
    states: LookStates,
    selected: Boolean,
    halo: Color,
  ): ChoicePalette

  protected abstract fun enabled(
    colors: LookColors,
    selected: Boolean,
    invalid: Boolean,
    halo: Color,
  ): ChoicePalette

  fun palette(
    colors: LookColors,
    states: LookStates,
    selected: Boolean,
    enabled: Boolean,
    invalid: Boolean = false,
  ): ChoicePalette {
    val halo = when {
      selected -> if (invalid) colors.danger else colors.accent
      invalid -> colors.dangerText
      else -> colors.text
    }
    return if (enabled) enabled(colors, selected, invalid, halo) else disabled(colors, states, selected, halo)
  }
}

@Composable
internal fun <T> spatialFastSpec(): AnimationSpec<T> =
  if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.spatial.fast.spec()

@Composable
internal fun currentTargetSize(): Dp =
  if (GlorianaTheme.widthClass.pointerDense) ElizabethTokens.targetDense else ElizabethTokens.targetTouch

@Composable
internal fun ChoiceHalo(source: MutableInteractionSource, color: Color) {
  CompositionLocalProvider(LocalContentColor provides color) {
    Box(
      Modifier
        .requiredSize(currentTargetSize())
        .indication(source, GlorianaIndication(GlorianaTheme.shapes.pill, GlorianaIndication.Feedback.LayerOnly)),
    )
  }
}

@Composable
fun GlorianaSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  label: String? = null,
  icons: Boolean = false,
  interactionSource: MutableInteractionSource? = null,
) {
  val source = interactionSource ?: remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val sizes = GlorianaTheme.sizes
  val pill = GlorianaTheme.shapes.pill
  val palette = ChoiceKind.Switch.palette(GlorianaTheme.colors, GlorianaTheme.states, checked, enabled)
  val trackColor by animateLookColor(palette.fill, label = "switch-track")
  val borderColor by animateLookColor(palette.border, label = "switch-border")
  val thumbColor by animateLookColor(palette.mark, label = "switch-thumb")
  val thumbFraction = animateFloatAsState(
    targetValue = if (checked) 1f else 0f,
    animationSpec = spatialFastSpec(),
    label = "switch-offset",
  )
  val labelModifier = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
  val toggleModifier = if (onCheckedChange != null) {
    Modifier.toggleable(checked, source, null, enabled, Role.Switch, onCheckedChange)
  } else {
    Modifier
  }

  Box(
    modifier.minimumInteractiveComponentSize().then(labelModifier).then(toggleModifier),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .size(sizes.switchWidth, sizes.switchHeight)
        .focusRing(source, pill)
        .background(trackColor, pill)
        .border(ElizabethTokens.focusWidth, borderColor, pill),
      contentAlignment = Alignment.CenterStart,
    ) {
      val travel = sizes.switchWidth - sizes.switchHeight
      Box(
        Modifier.size(sizes.switchHeight).layout { measurable, constraints ->
          val placeable = measurable.measure(constraints)
          val x = (travel.toPx() * thumbFraction.value).roundToInt()
          layout(placeable.width, placeable.height) { placeable.placeRelative(x, 0) }
        },
        contentAlignment = Alignment.Center,
      ) {
        ChoiceHalo(source, palette.halo)
        SwitchThumb(
          checked = checked,
          pressed = enabled && pressed,
          icons = icons,
          thumbColor = thumbColor,
          iconColor = palette.icon,
        )
      }
    }
  }
}

@Composable
private fun SwitchThumb(
  checked: Boolean,
  pressed: Boolean,
  icons: Boolean,
  thumbColor: Color,
  iconColor: Color,
) {
  val sizes = GlorianaTheme.sizes
  val targetThumb = when {
    pressed -> sizes.switchThumbPressed
    checked || icons -> sizes.switchThumbOn
    else -> sizes.switchThumbOff
  }
  val thumbDiameter = animateDpAsState(targetThumb, spatialFastSpec(), label = "switch-thumb-size")
  Box(
    Modifier
      .layout { measurable, _ ->
        val sizePx = thumbDiameter.value.roundToPx().coerceAtLeast(0)
        val placeable = measurable.measure(Constraints.fixed(sizePx, sizePx))
        layout(sizePx, sizePx) { placeable.place(0, 0) }
      }
      .background(thumbColor, GlorianaTheme.shapes.pill),
    contentAlignment = Alignment.Center,
  ) {
    if (icons) {
      Icon(
        painter = painterResource(if (checked) Res.drawable.ic_check_20 else Res.drawable.ic_close),
        contentDescription = null,
        modifier = Modifier.size(GlorianaTheme.spacing.s12),
        tint = iconColor,
      )
    }
  }
}
