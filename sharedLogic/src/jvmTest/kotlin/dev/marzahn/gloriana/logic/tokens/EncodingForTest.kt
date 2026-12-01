package dev.marzahn.gloriana.logic.tokens

import kotlin.test.Test
import kotlin.test.assertEquals

class EncodingForTest {
  @Test
  fun theModelIdPicksTheEncoding() {
    val expected = mapOf(
      "gpt-4o" to TokenEncoding.O200kBase,
      "gpt-4o-2024-08-06" to TokenEncoding.O200kBase,
      "chatgpt-4o-latest" to TokenEncoding.O200kBase,
      "gpt-4.1-nano" to TokenEncoding.O200kBase,
      "gpt-5" to TokenEncoding.O200kBase,
      "gpt-5-mini" to TokenEncoding.O200kBase,
      "gpt-5.1" to TokenEncoding.O200kBase,
      "gpt-5.1-codex" to TokenEncoding.O200kBase,
      "openai/gpt-4o:extended" to TokenEncoding.O200kBase,
      "openai/gpt-4o-mini:online" to TokenEncoding.O200kBase,
      "gpt-35-turbo" to TokenEncoding.Cl100kBase,
      "o1" to TokenEncoding.O200kBase,
      "o3-pro" to TokenEncoding.O200kBase,
      "o4-mini" to TokenEncoding.O200kBase,
      "openai/gpt-4o" to TokenEncoding.O200kBase,
      " GPT-4o " to TokenEncoding.O200kBase,
      "gpt-4" to TokenEncoding.Cl100kBase,
      "gpt-4-0613" to TokenEncoding.Cl100kBase,
      "gpt-3.5-turbo" to TokenEncoding.Cl100kBase,
      "openai/gpt-3.5-turbo-instruct" to TokenEncoding.Cl100kBase,
    )

    assertEquals(expected, expected.keys.associateWith(::encodingFor))
  }

  @Test
  fun aModelOutsideTheListedFamiliesHasNoEncoding() {
    val others = listOf(
      "gpt-4.5-preview",
      "gpt-4omni",
      "gpt-50",
      "gpt-355",
      "anthropic/claude-sonnet-4:thinking",
      "o",
      "o0",
      "olmo-2",
      "claude-opus-4",
      "deepseek-chat",
      "openai/gpt-4o/",
      "",
    )

    assertEquals(others.map { null }, others.map(::encodingFor))
  }
}
