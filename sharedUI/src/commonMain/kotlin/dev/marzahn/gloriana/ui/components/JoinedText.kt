package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.list_more
import dev.marzahn.gloriana.ui.resources.list_two
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun joinedInPairs(parts: List<String>, pair: StringResource): String =
  parts.drop(1).fold(parts.firstOrNull().orEmpty()) { joined, part -> stringResource(pair, joined, part) }

@Composable
fun joinedAsList(parts: List<String>): String = when (parts.size) {
  0, 1 -> parts.firstOrNull().orEmpty()
  else -> stringResource(Res.string.list_two, joinedInPairs(parts.dropLast(1), Res.string.list_more), parts.last())
}
