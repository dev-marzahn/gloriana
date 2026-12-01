package dev.marzahn.gloriana.logic.tokens

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface TokenCounter {
  suspend fun count(text: String, model: String, factor: TokenFactor): TokenCount
}

internal fun interface EncodedTokens {
  fun count(text: String, encoding: TokenEncoding): Int
}

internal class LocalTokenCounter(private val encoded: EncodedTokens) : TokenCounter {
  override suspend fun count(text: String, model: String, factor: TokenFactor): TokenCount =
    withContext(Dispatchers.Default) {
      when (val encoding = encodingFor(model)) {
        null -> TokenCount(estimatedTokens(text, factor), CountKind.Estimate)
        else -> TokenCount(encoded.count(text, encoding), CountKind.Exact)
      }
    }
}
