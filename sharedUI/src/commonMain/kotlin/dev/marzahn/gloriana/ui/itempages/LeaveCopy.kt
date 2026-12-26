package dev.marzahn.gloriana.ui.itempages

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.discard_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

class LeaveCopy(val title: String, val message: String, val quittingName: String) {
  fun page(discard: () -> Unit) = UnsavedPage(title, message, quittingName, discard)
}

class PageLeaving(val copy: LeaveCopy?, val losesEdits: () -> Boolean, val discard: () -> Unit)

sealed interface NewItemMessage {
  class Fixed(val message: StringResource) : NewItemMessage

  class ByName(val unnamed: StringResource, val named: StringResource) : NewItemMessage
}

class NewItemLeaveCopy(val title: StringResource, val message: NewItemMessage, val unnamedQuittingName: StringResource)

@Composable
fun leaveCopy(savedName: String?, typedName: String, newItem: NewItemLeaveCopy): LeaveCopy =
  savedName?.let { savedItemLeaveCopy(it) } ?: newItemLeaveCopy(typedName.trim(), newItem)

@Composable
fun fixedLeaveCopy(
  message: StringResource,
  quittingName: StringResource,
  title: StringResource = Res.string.discard_title,
) = LeaveCopy(stringResource(title), stringResource(message), stringResource(quittingName))

@Composable
fun savedItemLeaveCopy(name: String) = LeaveCopy(
  title = stringResource(Res.string.discard_title),
  message = stringResource(Res.string.changes_not_saved, name),
  quittingName = name,
)

@Composable
private fun newItemLeaveCopy(typedName: String, newItem: NewItemLeaveCopy) = LeaveCopy(
  title = stringResource(newItem.title),
  message = when (val message = newItem.message) {
    is NewItemMessage.Fixed -> stringResource(message.message)
    is NewItemMessage.ByName -> if (typedName.isEmpty()) {
      stringResource(message.unnamed)
    } else {
      stringResource(message.named, typedName)
    }
  },
  quittingName = typedName.ifEmpty { stringResource(newItem.unnamedQuittingName) },
)
