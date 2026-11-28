package dev.marzahn.gloriana.ui.connections

internal class PageSubject(private val context: PageContext, private val commands: ConnectionCommands) {
  fun on(intent: PageIntent.SubjectIntent) {
    val saved = context.page()?.saved ?: return
    val onStored = commands.onStored
    when (intent) {
      PageIntent.MakeDefault -> onStored.makeDefault(saved.id, saved.fields.name)
      PageIntent.AskToDelete -> onStored.askToDelete(saved.id)
      PageIntent.CancelDelete -> onStored.cancelDelete(saved.id)
      PageIntent.ConfirmDelete -> onStored.confirmDelete(saved.id, saved.fields.name)
    }
  }
}
