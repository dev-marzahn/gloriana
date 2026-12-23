package dev.marzahn.gloriana.logic.regexscripts.import

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.readWithin
import dev.marzahn.gloriana.logic.files.utf8Text
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJsonRead
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

sealed interface RegexScriptFileRead {
  data class Parsed(val scripts: List<RegexScript>) : RegexScriptFileRead

  data object NotRegexScripts : RegexScriptFileRead
}

class RegexScriptFileReader internal constructor(
  private val ids: IdFactory,
  private val fileReads: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun read(file: PickedFile): RegexScriptFileRead = withContext(fileReads) {
    when (val opened = failingAs<OpenedFile>(OpenedFile.Unavailable) { file.open() }) {
      OpenedFile.Unavailable -> RegexScriptFileRead.NotRegexScripts
      is OpenedFile.Opened -> opened.source.use { source ->
        when (val bytes = readWithin(JSON_FILE_LIMIT_BYTES, source::read)) {
          LimitedRead.TooLarge -> RegexScriptFileRead.NotRegexScripts
          is LimitedRead.Read -> {
            val text = utf8Text(bytes.bytes) ?: return@withContext RegexScriptFileRead.NotRegexScripts
            when (val parsed = RegexScriptJson.parse(text, ids::newId)) {
              is RegexScriptJsonRead.Parsed -> RegexScriptFileRead.Parsed(parsed.scripts)
              RegexScriptJsonRead.NotRegexScripts -> RegexScriptFileRead.NotRegexScripts
            }
          }
        }
      }
    }
  }
}
