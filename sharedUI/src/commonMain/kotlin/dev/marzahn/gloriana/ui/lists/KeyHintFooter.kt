package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_key_hint_up
import dev.marzahn.gloriana.ui.resources.list_keys_esc_back
import dev.marzahn.gloriana.ui.resources.list_keys_esc_done
import dev.marzahn.gloriana.ui.resources.list_keys_esc_put_back
import dev.marzahn.gloriana.ui.resources.list_keys_move
import dev.marzahn.gloriana.ui.resources.list_keys_space_drop
import dev.marzahn.gloriana.ui.resources.list_keys_space_lift
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

const val KEY_HINT_FOOTER_TAG = "key-hint-footer"

enum class KeyHints(internal val labels: List<StringResource>, private val needsSomethingOpen: Boolean = false) {
  Browse(listOf(Res.string.list_keys_esc_back), needsSomethingOpen = true),
  BrowseInFolder(listOf(Res.string.list_keys_esc_back, Res.string.folder_key_hint_up)),
  Reorder(listOf(Res.string.list_keys_space_lift, Res.string.list_keys_esc_done)),
  Lifted(listOf(Res.string.list_keys_move, Res.string.list_keys_space_drop, Res.string.list_keys_esc_put_back)),
  ;

  fun work(somethingOpen: Boolean): Boolean = somethingOpen || !needsSomethingOpen
}

@Composable
fun KeyHintFooter(hints: KeyHints, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val style = GlorianaTheme.type.material.labelSmall
  Column(modifier.fillMaxWidth().testTag(KEY_HINT_FOOTER_TAG)) {
    HorizontalDivider(color = colors.border)
    Row(
      Modifier.padding(vertical = spacing.s10, horizontal = spacing.s14),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      hints.labels.forEach { Text(stringResource(it), style = style, color = colors.textSubtle) }
    }
  }
}
