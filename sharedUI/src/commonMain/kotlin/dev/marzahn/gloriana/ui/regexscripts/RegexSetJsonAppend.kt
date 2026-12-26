package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.regex_added_from_json
import dev.marzahn.gloriana.ui.resources.regex_json_not_added_during_save
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

class RegexSetJsonAppend(
  private val fileReader: RegexScriptFileReader,
  private val sessions: RegexSetSessions,
  private val messages: AppMessages,
) {
  suspend fun append(edited: EditedRegexSet, latestStored: () -> RegexSet?, file: PickedFile) {
    when (val read = fileReader.read(file)) {
      RegexScriptFileRead.NotRegexScripts -> sessions.importNotes.setRejectedJsonFile(edited, file.name)
      is RegexScriptFileRead.Parsed -> {
        val added = sessions.edit(edited, latestStored(), RegexSetEdit.AppendScripts(read.scripts))
        val count = read.scripts.size
        val outcome = if (added) {
          getPluralString(Res.plurals.regex_added_from_json, count, count)
        } else {
          getString(Res.string.regex_json_not_added_during_save, file.name)
        }
        messages.show(AppMessage(outcome))
      }
    }
  }
}
