package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import dev.marzahn.gloriana.ui.components.MetaText
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.meta_creator
import dev.marzahn.gloriana.ui.resources.meta_creator_version
import dev.marzahn.gloriana.ui.resources.meta_dot_suffix
import dev.marzahn.gloriana.ui.resources.meta_version
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

sealed interface CharacterMeta {
  val spoken: String?

  data class Single(val text: String) : CharacterMeta {
    override val spoken: String? get() = null
  }

  data class Both(
    val creator: String,
    val separator: String,
    val version: String,
    override val spoken: String,
  ) : CharacterMeta
}

@Composable
fun characterMeta(creator: String, version: String): CharacterMeta? = when {
  creator.isNotBlank() && version.isNotBlank() -> CharacterMeta.Both(
    creator = stringResource(Res.string.meta_creator, creator),
    separator = stringResource(Res.string.meta_dot_suffix),
    version = stringResource(Res.string.meta_version, version),
    spoken = stringResource(Res.string.meta_creator_version, creator, version),
  )
  creator.isNotBlank() -> CharacterMeta.Single(stringResource(Res.string.meta_creator, creator))
  version.isNotBlank() -> CharacterMeta.Single(stringResource(Res.string.meta_version, version))
  else -> null
}

@Composable
fun FlowRowScope.CharacterHeaderMeta(meta: CharacterMeta?) {
  when (meta) {
    null -> Unit
    is CharacterMeta.Single -> MetaText(meta.text)
    is CharacterMeta.Both -> {
      CreatorWithSeparator(meta.creator, meta.separator)
      MetaText(meta.version)
    }
  }
}

@Composable
fun CharacterMetaRow(creator: String, version: String, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  when (val meta = characterMeta(creator, version)) {
    null -> Unit
    is CharacterMeta.Single -> MetaText(meta.text, modifier)
    is CharacterMeta.Both -> FlowRow(
      modifier.clearAndSetSemantics { text = AnnotatedString(meta.spoken) },
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
      verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      CreatorWithSeparator(meta.creator, meta.separator)
      MetaText(meta.version)
    }
  }
}

@Composable
fun characterMetaLine(creator: String, version: String): RowLine? = when (val meta = characterMeta(creator, version)) {
  null -> null
  is CharacterMeta.Single -> RowLine.Plain(meta.text)
  is CharacterMeta.Both -> RowLine.Formatted { style, color ->
    SplitMetaLayout(
      lead = { CreatorWithSeparator(meta.creator, meta.separator, Modifier.layoutId(SplitSlot.Lead), style, color) },
      tail = { MetaText(meta.version, Modifier.layoutId(SplitSlot.Tail), style, color) },
      modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(meta.spoken) },
    )
  }
}

@Composable
private fun CreatorWithSeparator(
  creator: String,
  separator: String,
  modifier: Modifier = Modifier,
  style: TextStyle = GlorianaTheme.type.material.bodyMedium,
  color: Color = GlorianaTheme.colors.textMuted,
) {
  Row(modifier) {
    MetaText(creator, Modifier.weight(1f, fill = false), style, color)
    MetaText(separator, style = style, color = color)
  }
}

internal enum class SplitSlot { Lead, Tail }

@Composable
internal fun SplitMetaLayout(
  lead: @Composable () -> Unit,
  tail: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gap = GlorianaTheme.spacing.s6
  Layout(content = { lead(); tail() }, modifier = modifier) { measurables, constraints ->
    val gapPx = gap.roundToPx()
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val leadMeasurable = measurables.first { it.layoutId == SplitSlot.Lead }
    val tailMeasurable = measurables.first { it.layoutId == SplitSlot.Tail }
    val (leadPlaceable, tailPlaceable) = if (constraints.hasBoundedWidth) {
      val usable = (constraints.maxWidth - gapPx).coerceAtLeast(0)
      val tailCap = (constraints.maxWidth / 2).coerceAtMost(usable)
      val tailMeasured = tailMeasurable.measure(loose.copy(maxWidth = tailCap))
      val leadCap = (usable - tailMeasured.width).coerceAtLeast(0)
      leadMeasurable.measure(loose.copy(maxWidth = leadCap)) to tailMeasured
    } else {
      leadMeasurable.measure(loose) to tailMeasurable.measure(loose)
    }
    val width = (leadPlaceable.width + gapPx + tailPlaceable.width)
      .coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = maxOf(leadPlaceable.height, tailPlaceable.height)
      .coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) {
      leadPlaceable.placeRelative(0, (height - leadPlaceable.height) / 2)
      tailPlaceable.placeRelative(leadPlaceable.width + gapPx, (height - tailPlaceable.height) / 2)
    }
  }
}
