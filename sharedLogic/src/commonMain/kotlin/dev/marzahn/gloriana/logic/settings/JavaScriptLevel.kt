package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal val JavaScriptLevelSetting = LibrarySetting("javaScriptLevel", JavaScriptLevel.serializer())

private val DefaultLevel = JavaScriptLevel.Off

@Serializable
enum class JavaScriptLevel {
  @SerialName("everywhere")
  Everywhere,

  @SerialName("chat_after_first_script")
  ChatAfterFirstScript,

  @SerialName("off")
  Off,
}

enum class JavaScriptLevelFailure { NotChanged, NoStorage }

class JavaScriptLevels(private val settings: LibrarySettings) {
  val level: Flow<JavaScriptLevel> = settings.observe(JavaScriptLevelSetting).map { it ?: DefaultLevel }

  suspend fun current(): JavaScriptLevel =
    failingAs(DefaultLevel) { settings.read(JavaScriptLevelSetting) ?: DefaultLevel }

  suspend fun choose(level: JavaScriptLevel): JavaScriptLevelFailure? =
    failingAs({ if (it.isStorageFull()) JavaScriptLevelFailure.NoStorage else JavaScriptLevelFailure.NotChanged }) {
      settings.write(JavaScriptLevelSetting, level)
      null
    }
}
