package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.allPages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.regex_added_from_json
import dev.marzahn.gloriana.ui.resources.regex_json_not_added_during_save
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

class RegexSetJsonAppend(
  private val fileReader: RegexScriptFileReader,
  private val sessions: RegexSetSessions,
  private val messages: AppMessages,
  private val scope: ApplicationScope,
) {
  private val setsWithOpenPages = MutableStateFlow(emptySet<Uuid>())

  fun openPagesAre(sets: Set<Uuid>) {
    setsWithOpenPages.value = sets
  }

  suspend fun appendToStored(set: EditedRegexSet.Stored, latestStored: () -> RegexSet?, file: PickedFile) =
    append(file, setOnPage = { set }, add = { sessions.edit(set, latestStored(), it) })

  fun appendToNew(set: EditedRegexSet.New, file: PickedFile) {
    scope.launch(Dispatchers.Main.immediate) {
      val read = this
      val firstSave = launch { sessions.session(set).first { it.saved } }
      launch {
        setsWithOpenPages.first { set.id !in it }
        read.cancel()
      }
      append(
        file,
        setOnPage = {
          val settled = sessions.session(set).first { !it.isSaving }
          if (settled.saved || firstSave.isCompleted) EditedRegexSet.Stored(set.id) else set
        },
        add = { !firstSave.isCompleted && sessions.edit(set, latestStored = null, it) },
      )
      coroutineContext.cancelChildren()
    }
  }

  private suspend fun append(
    file: PickedFile,
    setOnPage: suspend () -> EditedRegexSet,
    add: (RegexSetEdit.AppendScripts) -> Boolean,
  ) {
    when (val read = fileReader.read(file)) {
      RegexScriptFileRead.NotRegexScripts -> sessions.importNotes.setRejectedJsonFile(setOnPage(), file.name)
      is RegexScriptFileRead.Parsed -> {
        val added = add(RegexSetEdit.AppendScripts(read.scripts))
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

@Composable
internal fun RegexJsonReadsStopOnceTheirPagesClose(navigator: ShellNavigator) {
  val jsonAppend: RegexSetJsonAppend = koinInject()
  LaunchedEffect(jsonAppend, navigator) {
    snapshotFlow { navigator.allPages().filterIsInstance<RegexSetPart>().map { it.edited.id }.toSet() }
      .collect(jsonAppend::openPagesAre)
  }
}
