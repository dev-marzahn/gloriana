package dev.marzahn.gloriana.logic.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import kotlin.test.Test
import kotlin.test.assertEquals

private val rawPattern = Regex("Regex\\(\\s*\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL)
private val quotedPattern = Regex("Regex\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

private fun String.hasLoneClosingBrace(): Boolean {
  var escaped = false
  var openQuantifier = false
  for (character in this) {
    when {
      escaped -> escaped = false
      character == '\\' -> escaped = true
      character == '{' -> openQuantifier = true
      character == '}' && !openQuantifier -> return true
      character == '}' -> openQuantifier = false
    }
  }
  return false
}

private fun KoScope.patternsWithLoneClosingBrace(): List<String> = files.flatMap { file ->
  val raw = rawPattern.findAll(file.text).map { it.groupValues[1] }
  val quoted = quotedPattern.findAll(file.text).map { it.groupValues[1].replace("\\\\", "\\") }
  (raw + quoted).filter { it.hasLoneClosingBrace() }.map { "${file.nameWithExtension}: $it" }.toList()
}

class RegexBracesTest {
  @Test
  fun everyClosingBraceInAPatternIsEscapedOrEndsAQuantifierSoAndroid8CanCompileIt() {
    assertEquals(emptyList(), Konsist.scopeFromProduction().patternsWithLoneClosingBrace())
  }

  @Test
  fun aLoneClosingBraceIsCaughtInRawAndQuotedPatterns() {
    assertEquals(
      listOf("LoneClosingBrace.kt: \\{\\{(char)}}", "LoneClosingBrace.kt: \\{name}"),
      Konsist.scopeFromDirectory("sharedLogic/src/jvmTest/resources/regexBraces").patternsWithLoneClosingBrace(),
    )
  }
}
