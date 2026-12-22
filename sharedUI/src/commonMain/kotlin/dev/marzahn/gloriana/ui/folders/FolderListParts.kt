package dev.marzahn.gloriana.ui.folders

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.ic_add_20
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun emptyLibraryContent(
  icon: DrawableResource,
  heading: StringResource,
  text: StringResource,
  onCreate: () -> Unit,
): TopLevelContent.Empty = TopLevelContent.Empty(
  EmptyBlock(
    icon = icon,
    heading = stringResource(heading),
    text = stringResource(text),
    action = EmptyAction(
      stringResource(Res.string.add),
      Res.drawable.ic_add_20,
      onCreate,
      enabled = true,
    ),
  ),
)
