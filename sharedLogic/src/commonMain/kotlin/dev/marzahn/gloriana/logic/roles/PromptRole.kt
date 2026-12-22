package dev.marzahn.gloriana.logic.roles

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PromptRole(internal val key: String) {
  @SerialName("system") System("system"),
  @SerialName("user") User("user"),
  @SerialName("assistant") Assistant("assistant"),
  ;

  internal companion object {
    fun of(key: String?): PromptRole? = entries.firstOrNull { it.key == key }
  }
}
