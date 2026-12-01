package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.ui.components.GlorianaDropdownField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.card_lorebook_field
import dev.marzahn.gloriana.ui.resources.card_lorebook_hint
import dev.marzahn.gloriana.ui.resources.card_lorebook_none
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private sealed interface CardChoice {
  data object None : CardChoice

  data class Of(val lorebook: LorebookItem) : CardChoice
}

@Composable
internal fun CardLorebookField(
  attachments: AttachedLorebooks,
  picked: Uuid?,
  enabled: Boolean,
  onPick: (Uuid?) -> Unit,
) {
  val options = attachments.attached.map(CardChoice::Of) + CardChoice.None
  val none = stringResource(Res.string.card_lorebook_none)
  LabelledField(
    stringResource(Res.string.card_lorebook_field),
    hint = AnnotatedString(stringResource(Res.string.card_lorebook_hint)),
  ) {
    GlorianaDropdownField(
      selected = options.firstOrNull { it is CardChoice.Of && it.lorebook.id == picked } ?: CardChoice.None,
      options = options,
      label = { choice -> if (choice is CardChoice.Of) choice.lorebook.name else none },
      onSelect = { choice -> onPick((choice as? CardChoice.Of)?.lorebook?.id) },
      placeholder = none,
      modifier = Modifier.fillMaxWidth(),
      enabled = enabled,
    )
  }
}
