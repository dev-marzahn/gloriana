package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.not_made_default
import dev.marzahn.gloriana.ui.resources.not_made_default_detail
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

enum class NotDeleted { Failed, IsDefault }

fun DefaultedDeleteResult.notDeleted(): NotDeleted? = when (this) {
  DefaultedDeleteResult.Deleted, DefaultedDeleteResult.Gone -> null
  DefaultedDeleteResult.IsDefault -> NotDeleted.IsDefault
  DefaultedDeleteResult.ChatsHaveNoDefault, DefaultedDeleteResult.Failed -> NotDeleted.Failed
}

class RefusedAsDefaultCopy(val headline: StringResource, val detail: StringResource)

sealed interface DefaultDeletion {
  class Refused(val menuDetail: StringResource, val note: RefusedAsDefaultCopy) : DefaultDeletion

  data object Allowed : DefaultDeletion
}

@Composable
fun NotDeletedNote(
  why: NotDeleted,
  name: String,
  default: DefaultDeletion,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  when (why) {
    NotDeleted.Failed -> NotDeletedNote(name, onRetry, modifier)
    NotDeleted.IsDefault -> when (default) {
      is DefaultDeletion.Refused -> RefusedAsDefaultNote(default.note, name, modifier)
      DefaultDeletion.Allowed -> NotDeletedNote(name, onRetry, modifier)
    }
  }
}

@Composable
private fun RefusedAsDefaultNote(copy: RefusedAsDefaultCopy, name: String, modifier: Modifier = Modifier) {
  NoteCard(modifier) {
    NoteLine(boldThenPlain(stringResource(copy.headline, name), stringResource(copy.detail)))
  }
}

@Composable
fun NotMadeDefaultNote(name: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
  RetryNote(stringResource(Res.string.not_made_default, name), Res.string.not_made_default_detail, modifier, onRetry)
}
