package dev.marzahn.gloriana.logic.tokens

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ExactCountTest {
  private val counter = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100)))

  @Test
  fun o200kModelsCountAsOpenAiTiktokenDoes() = runTest {
    for (model in listOf("gpt-4o", "gpt-4o-mini", "gpt-4.1", "gpt-5", "gpt-5.1", "o3", "openai/o1-mini")) {
      assertEquals(
        goldens.map { TokenCount(it.tiktokenO200kEncodeOrdinary,CountKind.Exact) },
        goldens.map { counter.count(it.text, model, TokenFactor.Neutral) },
        model,
      )
    }
  }

  @Test
  fun cl100kModelsCountAsOpenAiTiktokenDoes() = runTest {
    for (model in listOf("gpt-4", "gpt-4-turbo", "gpt-3.5-turbo")) {
      assertEquals(
        goldens.map { TokenCount(it.tiktokenCl100kEncodeOrdinary,CountKind.Exact) },
        goldens.map { counter.count(it.text, model, TokenFactor.Neutral) },
        model,
      )
    }
  }

  @Test
  fun anExactCountIgnoresTheFactor() = runTest {
    assertEquals(
      TokenCount(10, CountKind.Exact),
      counter.count(goldens[2].text, "gpt-4o", TokenFactor.Neutral.calibrated(reported = 300, sent = estimate(100))),
    )
  }

  @Test
  fun anyOtherModelIsAnEstimate() = runTest {
    for (model in listOf("claude-sonnet-4-5", "anthropic/claude-opus-4", "llama-3.1-70b", "gpt-4.5-preview", "")) {
      assertEquals(CountKind.Estimate, counter.count("hello world", model, TokenFactor.Neutral).kind, model)
    }
  }

  private class Golden(val text: String, val tiktokenO200kEncodeOrdinary: Int, val tiktokenCl100kEncodeOrdinary: Int)

  private companion object {
    val goldens = listOf(
      Golden("hello world", tiktokenO200kEncodeOrdinary = 2, tiktokenCl100kEncodeOrdinary = 2),
      Golden("tiktoken is great!", tiktokenO200kEncodeOrdinary = 6, tiktokenCl100kEncodeOrdinary = 6),
      Golden(
        "The quick brown fox jumps over the lazy dog.",
        tiktokenO200kEncodeOrdinary = 10,
        tiktokenCl100kEncodeOrdinary = 10,
      ),
      Golden("我们今天去公园散步吧。", tiktokenO200kEncodeOrdinary = 9, tiktokenCl100kEncodeOrdinary = 13),
      Golden("Kira said: 「こんにちは」 and waved 👋🏽.", tiktokenO200kEncodeOrdinary = 14, tiktokenCl100kEncodeOrdinary = 15),
      Golden("<|endoftext|> is just text here", tiktokenO200kEncodeOrdinary = 11, tiktokenCl100kEncodeOrdinary = 11),
      Golden(
        "    def f(x):\n        return x ** 2\n",
        tiktokenO200kEncodeOrdinary = 12,
        tiktokenCl100kEncodeOrdinary = 12,
      ),
      Golden("Ünïcödé façade — naïve café", tiktokenO200kEncodeOrdinary = 10, tiktokenCl100kEncodeOrdinary = 13),
    )
  }
}
