package dev.marzahn.gloriana.logic.tokens

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EstimateTest {
  private val counter = LocalTokenCounter(EncodedTokens { _, _ -> error("an estimate encodes nothing") })

  @Test
  fun latinTextIsFourCharactersAToken() = runTest {
    assertEquals(TokenCount(11, CountKind.Estimate), counter.count(THE_FOX, "claude-sonnet-4-5", TokenFactor.Neutral))
  }

  @Test
  fun cjkTextIsOneCharacterAToken() = runTest {
    assertEquals(TokenCount(11, CountKind.Estimate), counter.count("我们今天去公园散步吧。", "deepseek-chat", TokenFactor.Neutral))
    assertEquals(TokenCount(5, CountKind.Estimate), counter.count("안녕하세요", "deepseek-chat", TokenFactor.Neutral))
  }

  @Test
  fun mixedTextAddsEachScriptsShare() = runTest {
    val mixed = "Kira said: 「こんにちは」 and waved."

    assertEquals(ScriptCharacters(alphabetic = 22, cjk = 7), scriptCharacters(mixed))
    assertEquals(TokenCount(13, CountKind.Estimate), counter.count(mixed, "claude-sonnet-4-5", TokenFactor.Neutral))
  }

  @Test
  fun aCharacterOutsideTheBasicPlaneCountsOnce() {
    assertEquals(ScriptCharacters(alphabetic = 2, cjk = 2), scriptCharacters("👋🏽𠀀丽"))
  }

  @Test
  fun theFactorScalesTheEstimate() = runTest {
    val factor = TokenFactor.Neutral.calibrated(reported = 300, sent = estimate(100))

    assertEquals(1.4, factor.value, 1e-9)
    assertEquals(TokenCount(16, CountKind.Estimate), counter.count(THE_FOX, "claude-sonnet-4-5", factor))
  }

  @Test
  fun emptyTextIsNoTokens() = runTest {
    assertEquals(TokenCount(0, CountKind.Estimate), counter.count("", "claude-sonnet-4-5", TokenFactor.Neutral))
  }

  private companion object {
    const val THE_FOX = "The quick brown fox jumps over the lazy dog."
  }
}
