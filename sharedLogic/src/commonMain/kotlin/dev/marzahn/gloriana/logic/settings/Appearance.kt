package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal val AppearanceSetting = LibrarySetting("appearance", Appearance.serializer())

@Serializable
enum class Appearance {
  @SerialName("system")
  SystemDefault,

  @SerialName("light")
  Light,

  @SerialName("dark")
  Dark,
  ;

  fun isDark(systemInDarkTheme: Boolean): Boolean = when (this) {
    SystemDefault -> systemInDarkTheme
    Light -> false
    Dark -> true
  }

  companion object {
    val Default: Appearance = SystemDefault
  }
}

enum class AppearanceFailure { NotChanged, NoStorage }

class Appearances(private val settings: LibrarySettings) {
  val choice: Flow<Appearance> = settings.observe(AppearanceSetting).map { it ?: Appearance.Default }

  suspend fun current(): Appearance =
    failingAs(Appearance.Default) { settings.read(AppearanceSetting) ?: Appearance.Default }

  suspend fun choose(choice: Appearance): AppearanceFailure? =
    failingAs({ if (it.isStorageFull()) AppearanceFailure.NoStorage else AppearanceFailure.NotChanged }) {
      settings.write(AppearanceSetting, choice)
      null
    }
}
