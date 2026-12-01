package dev.marzahn.gloriana.ui.contextlog

import kotlin.uuid.Uuid

internal class ContextLogsActions(val onBack: () -> Unit, val onOpen: (Uuid) -> Unit, val onRetry: () -> Unit)

internal class ContextLogActions(
  val onBack: () -> Unit,
  val onShowLogs: () -> Unit,
  val onIntent: (ContextLogIntent) -> Unit,
)
