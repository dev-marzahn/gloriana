package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.role_assistant
import dev.marzahn.gloriana.ui.resources.role_system
import dev.marzahn.gloriana.ui.resources.role_user
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal val PromptRole.label: StringResource
  get() = when (this) {
    PromptRole.System -> Res.string.role_system
    PromptRole.User -> Res.string.role_user
    PromptRole.Assistant -> Res.string.role_assistant
  }

@Composable
internal fun promptRoleSegments(): List<Segment<PromptRole>> =
  PromptRole.entries.map { Segment(it, stringResource(it.label)) }
