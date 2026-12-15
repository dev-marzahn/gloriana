package dev.marzahn.gloriana.ui.personas

class PersonaPageActions(
  val onBack: () -> Unit,
  val onIntent: (PersonaIntent) -> Unit,
  val onAvatar: () -> Unit,
  val onChooseAvatar: () -> Unit,
  val onToggleFavourite: () -> Unit = {},
  val onMoveToFolder: () -> Unit = {},
)
