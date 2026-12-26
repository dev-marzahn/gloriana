package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.connection.SamplersUpdateResult
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.samplers_copied
import org.jetbrains.compose.resources.getPluralString

internal val SamplersUpdateResult.copyFailure: CopyFailure?
  get() = when (this) {
    SamplersUpdateResult.Updated, SamplersUpdateResult.Unchanged -> null
    SamplersUpdateResult.StorageFull -> CopyFailure.Storage
    SamplersUpdateResult.Gone -> CopyFailure.ConnectionDeleted
    SamplersUpdateResult.Unreadable, SamplersUpdateResult.Failed, is SamplersUpdateResult.Refused ->
      CopyFailure.Other
  }

internal suspend fun AppMessages.showSamplersCopied(count: Int, connectionName: String) =
  show(AppMessage(getPluralString(Res.plurals.samplers_copied, count, count, connectionName)))
