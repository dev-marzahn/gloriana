package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_comment_20
import dev.marzahn.gloriana.ui.resources.start_chat
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Composable
fun StartChatButton(
  characterId: Uuid,
  modifier: Modifier = Modifier,
  onChatOpen: () -> Unit = {},
  kind: ButtonKind = ButtonKind.Primary,
) {
  var starting by rememberSaveable { mutableStateOf(false) }
  GlorianaButton(
    stringResource(Res.string.start_chat),
    { starting = true },
    modifier,
    kind = kind,
    icon = Res.drawable.ic_add_comment_20,
  )
  if (starting) {
    StartChatSheet(
      characterId,
      onDismiss = { starting = false },
      onChatOpen = {
        starting = false
        onChatOpen()
      },
    )
  }
}
