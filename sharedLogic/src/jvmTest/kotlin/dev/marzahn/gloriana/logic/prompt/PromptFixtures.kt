package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor

internal fun lengthCounter(kind: CountKind = CountKind.Exact): TokenCounter = object : TokenCounter {
  override suspend fun count(text: String, model: String, factor: TokenFactor) = TokenCount(text.length, kind)
}

internal fun target(contextTokens: Int, format: ApiFormat = ApiFormat.OpenAiChatCompletions) = PromptTarget(
  ConnectionFields(
    name = "Host",
    format = format,
    baseUrl = "https://api.example.com/v1",
    model = "model-1",
    hostContextTokens = contextTokens,
  ),
  TokenFactor.Neutral,
)

internal fun contextFor(budget: Int): Int = (budget..budget * 2).first { target(it).connection.promptBudget == budget }
