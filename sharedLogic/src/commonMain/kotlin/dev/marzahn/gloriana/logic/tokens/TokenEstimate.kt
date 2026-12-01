package dev.marzahn.gloriana.logic.tokens

import kotlin.math.ceil

private const val ALPHABETIC_CHARACTERS_PER_TOKEN = 4.0
private const val CJK_CHARACTERS_PER_TOKEN = 1.0

private val cjkBlocks = listOf(
  'ᄀ'..'ᇿ',
  '⺀'..'⿟',
  '　'..'䶿',
  '一'..'鿿',
  'ꥠ'..'꥿',
  '가'..'퟿',
  '豈'..'﫿',
  '＀'..'￯',
)

private val cjkSupplementaryPlanes = '\uD840'..'\uD8BF'

internal data class ScriptCharacters(val alphabetic: Int, val cjk: Int)

internal fun scriptCharacters(text: String): ScriptCharacters {
  var alphabetic = 0
  var cjk = 0
  for (char in text) {
    when {
      char.isLowSurrogate() -> Unit
      char in cjkSupplementaryPlanes || cjkBlocks.any { char in it } -> cjk++
      else -> alphabetic++
    }
  }
  return ScriptCharacters(alphabetic, cjk)
}

internal fun estimatedTokens(text: String, factor: TokenFactor): Int {
  val characters = scriptCharacters(text)
  val unscaled = characters.alphabetic / ALPHABETIC_CHARACTERS_PER_TOKEN + characters.cjk / CJK_CHARACTERS_PER_TOKEN
  return ceil(factor.value * unscaled).toInt()
}
