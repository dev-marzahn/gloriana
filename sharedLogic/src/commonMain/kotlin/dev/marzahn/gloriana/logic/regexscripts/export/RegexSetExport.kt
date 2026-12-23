package dev.marzahn.gloriana.logic.regexscripts.export

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.fileNameBase
import dev.marzahn.gloriana.logic.files.writeAll
import dev.marzahn.gloriana.logic.files.writeInBackground
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import org.koin.core.module.Module
import kotlin.uuid.Uuid

private const val MIN_INDEX_DIGITS = 2
private const val JSON_EXTENSION = ".json"

sealed interface RegexSetExportResult {
  data object Exported : RegexSetExportResult

  data object Gone : RegexSetExportResult

  data object Unreadable : RegexSetExportResult

  data class Failed(val problem: ExportProblem) : RegexSetExportResult
}

internal interface RegexZipWriter {
  fun write(entries: List<Pair<String, String>>, sink: ByteSink)
}

internal expect val regexSetExportModule: Module

class RegexSetExport internal constructor(
  private val repository: RegexSetRepository,
  private val zipWriter: RegexZipWriter,
) {
  suspend fun exportSet(id: Uuid, destination: ExportDestination): RegexSetExportResult =
    when (val stored = readSet(id)) {
      StoredSetRead.Gone -> RegexSetExportResult.Gone
      StoredSetRead.Unreadable -> RegexSetExportResult.Unreadable
      is StoredSetRead.Found -> {
        val entries = zipEntriesFor(stored.set)
        destination.writeInBackground { sink -> zipWriter.write(entries, sink) }.asExportResult()
      }
    }

  suspend fun exportScript(setId: Uuid, scriptId: Uuid, destination: ExportDestination): RegexSetExportResult =
    when (val stored = readSet(setId)) {
      StoredSetRead.Gone -> RegexSetExportResult.Gone
      StoredSetRead.Unreadable -> RegexSetExportResult.Unreadable
      is StoredSetRead.Found -> {
        val script = stored.set.scripts.firstOrNull { it.id == scriptId } ?: return RegexSetExportResult.Gone
        val bytes = RegexScriptJson.toJson(script).encodeToByteArray()
        destination.writeInBackground { sink -> sink.writeAll(bytes) }.asExportResult()
      }
    }

  private suspend fun readSet(id: Uuid): StoredSetRead = failingAs(StoredSetRead.Unreadable) {
    repository.find(id)?.let(StoredSetRead::Found) ?: StoredSetRead.Gone
  }
}

fun regexScriptExportName(scriptName: String): String = "regex-${fileNameBase(scriptName)}"

internal fun zipEntriesFor(set: RegexSet): List<Pair<String, String>> {
  val width = maxOf(MIN_INDEX_DIGITS, set.scripts.size.toString().length)
  return set.scripts.mapIndexed { index, script ->
    val number = (index + 1).toString().padStart(width, '0')
    val base = fileNameBase(script.scriptName)
    "$number-$base$JSON_EXTENSION" to RegexScriptJson.toJson(script)
  }
}

private sealed interface StoredSetRead {
  data class Found(val set: RegexSet) : StoredSetRead

  data object Gone : StoredSetRead

  data object Unreadable : StoredSetRead
}

private fun ExportWrite.asExportResult(): RegexSetExportResult = when (this) {
  ExportWrite.Written -> RegexSetExportResult.Exported
  is ExportWrite.Failed -> RegexSetExportResult.Failed(problem)
}
