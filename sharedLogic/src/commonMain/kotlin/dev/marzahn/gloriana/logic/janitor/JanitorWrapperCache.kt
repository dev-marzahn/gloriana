package dev.marzahn.gloriana.logic.janitor

import kotlinx.serialization.Serializable

@Serializable
internal data class JanitorWrapper(
  val descriptionOpen: String,
  val descriptionClose: String,
  val scenarioOpen: String,
  val scenarioClose: String,
  val examplesOpen: String,
  val examplesClose: String,
) {
  fun parse(systemPrompt: String): ExtractedDefinition? {
    val description = extractBetween(systemPrompt, descriptionOpen, descriptionClose) ?: return null
    val scenario = extractBetween(systemPrompt, scenarioOpen, scenarioClose).orEmpty()
    val examples = extractBetween(systemPrompt, examplesOpen, examplesClose).orEmpty()
    return ExtractedDefinition(
      description = description,
      scenario = scenario,
      exampleDialogs = examples,
    )
  }

  companion object {
    val Default = JanitorWrapper(
      descriptionOpen = "<persona>",
      descriptionClose = "</persona>",
      scenarioOpen = "<scenario>",
      scenarioClose = "</scenario>",
      examplesOpen = "<example_dialogs>",
      examplesClose = "</example_dialogs>",
    )

    fun learnFrom(systemPrompt: String, dummy: JanitorCharacterDto): JanitorWrapper? {
      val descTags = dummy.personality?.trim()?.takeIf(String::isNotEmpty)
        ?.let { findEnclosingTags(systemPrompt, it) }
        ?: return null
      val scenTags = dummy.scenario?.trim()?.takeIf(String::isNotEmpty)
        ?.let { findEnclosingTags(systemPrompt, it) }
        ?: (Default.scenarioOpen to Default.scenarioClose)
      val exTags = dummy.exampleDialogs?.trim()?.takeIf(String::isNotEmpty)
        ?.let { findEnclosingTags(systemPrompt, it) }
        ?: (Default.examplesOpen to Default.examplesClose)
      return JanitorWrapper(
        descriptionOpen = descTags.first,
        descriptionClose = descTags.second,
        scenarioOpen = scenTags.first,
        scenarioClose = scenTags.second,
        examplesOpen = exTags.first,
        examplesClose = exTags.second,
      )
    }
  }
}

internal interface JanitorWrapperStore {
  fun read(): JanitorWrapper?

  fun write(wrapper: JanitorWrapper)

  companion object {
    val None = object : JanitorWrapperStore {
      override fun read(): JanitorWrapper? = null

      override fun write(wrapper: JanitorWrapper) = Unit
    }
  }
}

private fun extractBetween(text: String, open: String, close: String): String? {
  val start = text.indexOf(open)
  val contentStart = if (start >= 0) start + open.length else -1
  val end = if (contentStart >= 0) text.indexOf(close, contentStart) else -1
  return if (contentStart >= 0 && end >= 0) text.substring(contentStart, end) else null
}

private fun findEnclosingTags(prompt: String, needle: String): Pair<String, String>? {
  val index = prompt.indexOf(needle)
  if (index < 0) return null
  val before = prompt.substring(0, index)
  val openStart = before.lastIndexOf('<')
  val openEnd = before.lastIndexOf('>')
  val after = prompt.substring(index + needle.length)
  val closeStart = after.indexOf("</")
  val closeEnd = if (closeStart >= 0) after.indexOf('>', closeStart) else -1
  val valid = openStart >= 0 && openEnd > openStart && closeStart >= 0 && closeEnd > closeStart
  return if (valid) {
    before.substring(openStart, openEnd + 1) to after.substring(closeStart, closeEnd + 1)
  } else {
    null
  }
}
