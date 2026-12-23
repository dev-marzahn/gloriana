package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.images.WrittenImage
import dev.marzahn.gloriana.ui.rendering.blocks.CollapsibleBlock
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private const val LAST_SMALL_HEADING = 3
private const val CODE_BLOCK = 0.9f
private val QuoteBar = 2.dp
private val QuoteInset = 12.dp

@Composable
fun FieldContent(
  blocks: List<FieldBlock>,
  panel: Color,
  modifier: Modifier = Modifier,
  reading: TextStyle = GlorianaTheme.type.reading,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    blocks.forEach { FieldBlockView(it, panel, reading) }
  }
}

@Composable
private fun FieldBlockView(block: FieldBlock, panel: Color, reading: TextStyle) {
  val colors = GlorianaTheme.colors
  when (block) {
    is FieldBlock.Paragraph -> FieldText(block.inlines, reading, panel)
    is FieldBlock.Heading -> FieldText(block.inlines, headingStyle(block.level), panel)
    is FieldBlock.ItemList -> ItemListView(block, panel, reading)
    is FieldBlock.Quote -> {
      val bar = Modifier.drawBehind { drawRect(colors.borderStrong, size = size.copy(width = QuoteBar.toPx())) }
      FieldContent(block.blocks, panel, Modifier.fillMaxWidth().then(bar).padding(start = QuoteInset), reading)
    }
    is FieldBlock.Preformatted -> Preformatted(block.text, reading)
    FieldBlock.Rule -> HorizontalDivider(thickness = 1.dp, color = colors.border)
    is FieldBlock.Details -> DetailsView(block)
    is FieldBlock.Image -> WrittenImage(block.url, block.alt)
    is FieldBlock.AsWritten -> Text(block.text, style = reading, color = colors.textMuted)
  }
}

@Composable
@ReadOnlyComposable
private fun headingStyle(level: Int): TextStyle {
  val material = GlorianaTheme.type.material
  val display = GlorianaTheme.fonts.display
  return if (level <= LAST_SMALL_HEADING) material.titleLarge else material.titleMedium.copy(fontFamily = display)
}

@Composable
private fun ItemListView(list: FieldBlock.ItemList, panel: Color, reading: TextStyle) {
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
    list.items.forEachIndexed { index, item ->
      val marker = when {
        item.task == TaskMark.Done -> "☑"
        item.task == TaskMark.Open -> "☐"
        list.ordered -> "${list.start + index}."
        else -> "•"
      }
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        Text(marker, style = reading, color = GlorianaTheme.colors.textMuted)
        FieldContent(item.blocks, panel, Modifier.weight(1f), reading)
      }
    }
  }
}

internal fun codeBlockStyle(reading: TextStyle, mono: FontFamily): TextStyle =
  reading.copy(fontFamily = mono, fontSize = reading.fontSize * CODE_BLOCK)

@Composable
private fun Preformatted(text: String, reading: TextStyle) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.tag
  Box(
    Modifier
      .fillMaxWidth()
      .background(colors.surface2, shape)
      .border(1.dp, colors.borderSubtle, shape)
      .horizontalScroll(rememberScrollState())
      .padding(GlorianaTheme.spacing.s10),
  ) {
    Text(
      text,
      style = codeBlockStyle(reading, GlorianaTheme.fonts.mono),
      color = colors.text,
      softWrap = false,
    )
  }
}

@Composable
private fun DetailsView(details: FieldBlock.Details) {
  var open by rememberSaveable(details) { mutableStateOf(false) }
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type
  CollapsibleBlock(
    open = open,
    onToggle = { open = !open },
    summary = {
      if (details.summary.isEmpty()) {
        Text(stringResource(Res.string.details_summary), style = type.reading, color = colors.text)
      } else {
        FieldText(details.summary, type.reading, colors.surface2)
      }
    },
  ) {
    FieldContent(details.blocks, colors.surface2, reading = type.readingSmall)
  }
}

