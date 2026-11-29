package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.import_choose
import dev.marzahn.gloriana.ui.resources.import_importing
import dev.marzahn.gloriana.ui.resources.import_needs_answer
import dev.marzahn.gloriana.ui.resources.import_waiting
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
fun ImportStatusLine(status: RunningStatus, onChoose: (() -> Unit)?, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier) {
    when (status) {
      RunningStatus.Importing -> RunningLine(stringResource(Res.string.import_importing))
      RunningStatus.Waiting ->
        Text(stringResource(Res.string.import_waiting), style = type.bodySmall, color = colors.textSubtle)
      RunningStatus.NeedsAnswer -> {
        Text(stringResource(Res.string.import_needs_answer), style = type.bodySmall, color = colors.accentText)
        onChoose?.let { GlorianaButton(stringResource(Res.string.import_choose), it, size = ButtonSize.Small) }
      }
    }
  }
}
