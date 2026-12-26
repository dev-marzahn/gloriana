package dev.marzahn.gloriana.ui.connections

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.ui.components.InfoLine
import dev.marzahn.gloriana.ui.components.MutedLine
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.sampler_kept
import dev.marzahn.gloriana.ui.resources.samplers_pick_format
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.crossfadeLayout
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SamplerRows(editing: FormEditing) {
  val motion = GlorianaTheme.motion
  AnimatedContent(
    targetState = editing.form.format,
    transitionSpec = { motion.crossfadeLayout() },
  ) { format ->
    if (format == null) {
      MutedLine(stringResource(Res.string.samplers_pick_format))
    } else {
      FormatSamplers(editing, format)
    }
  }
}

@Composable
private fun FormatSamplers(editing: FormEditing, format: ApiFormat) {
  val samplers = editing.form.samplers
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s14)) {
    format.samplerRanges.forEach { (sampler, range) ->
      val field = FormField.SamplerField(sampler)
      SamplerRow(
        sampler = sampler,
        range = range,
        text = samplers[sampler],
        hint = stringResource(sampler.about(SeedFallback.ModelSettings)),
        errorText = sampler.rowError(samplers[sampler], range, refused = editing.error(field)?.text()) {
          SamplerError.OutOfRange(it, format, range)
        },
        lastValid = samplers.lastValid(sampler),
        onChange = { text -> editing.typeSampler(sampler, text, range) },
        controlModifier = Modifier.focusRequester(editing.focus(field)),
        enabled = editing.enabled,
      )
    }
    Sampler.entries.filter { it !in format.samplerRanges && samplers.holdsValue(it) }.forEach { sampler ->
      InfoLine(stringResource(Res.string.sampler_kept, stringResource(sampler.label), stringResource(format.label)))
    }
  }
}
