package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer

class LibrarySetting<T : Any>(val key: String, val serializer: KSerializer<T>)

class LibrarySettings(private val database: GlorianaDatabase, private val clock: UpdatedAtClock) {
  private val dao = database.librarySettingDao()

  fun <T : Any> observe(setting: LibrarySetting<T>): Flow<T?> =
    dao.observe(setting.key).map { it?.value?.let(setting::decodeOrNull) }.distinctUntilChanged()

  suspend fun <T : Any> read(setting: LibrarySetting<T>): T? = dao.find(setting.key)?.value?.let(setting::decodeOrNull)

  suspend fun <T : Any> write(setting: LibrarySetting<T>, value: T?) {
    database.writeTransaction { writeInTransaction(setting, value, dao.find(setting.key)) }
  }

  suspend fun <T : Any, R> update(setting: LibrarySetting<T>, change: (T?) -> SettingChange<T, R>): R =
    database.writeTransaction {
      val previous = dao.find(setting.key)
      when (val decided = change(previous?.value?.let(setting::decodeOrThrow))) {
        is SettingChange.Keep -> decided.result
        is SettingChange.Write -> {
          writeInTransaction(setting, decided.value, previous)
          decided.result
        }
      }
    }

  private suspend fun <T : Any> writeInTransaction(
    setting: LibrarySetting<T>,
    value: T?,
    previous: LibrarySettingEntity?,
  ) {
    dao.upsert(
      LibrarySettingEntity(
        key = setting.key,
        value = value?.let { StoredJson.encodeToString(setting.serializer, it) },
        updatedAt = clock.updatedAt(previous?.updatedAt),
      ),
    )
  }
}

sealed interface SettingChange<out T : Any, out R> {
  val result: R

  data class Write<T : Any, R>(val value: T?, override val result: R) : SettingChange<T, R>

  data class Keep<R>(override val result: R) : SettingChange<Nothing, R>
}

private fun <T : Any> LibrarySetting<T>.decodeOrNull(stored: String): T? =
  StoredJson.decodedOrNull(serializer, stored)

private fun <T : Any> LibrarySetting<T>.decodeOrThrow(stored: String): T =
  StoredJson.decodeFromString(serializer, stored)
