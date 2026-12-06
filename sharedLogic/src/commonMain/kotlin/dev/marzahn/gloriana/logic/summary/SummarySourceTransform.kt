package dev.marzahn.gloriana.logic.summary

import kotlin.uuid.Uuid

fun interface SummarySourceTransform {
  suspend fun transform(text: String, chatId: Uuid): String

  companion object {
    val Identity = SummarySourceTransform { text, _ -> text }
  }
}
