package dev.marzahn.gloriana.detekt

import dev.detekt.api.Config
import dev.detekt.api.RuleName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GlorianaRuleSetProviderTest {
  private val ruleSet = GlorianaRuleSetProvider().instance()

  private val ruleNames = listOf(HardcodedUiText.NAME, RawColor.NAME, RawFontSize.NAME, RawAnimationDuration.NAME)

  @Test
  fun providesEveryRuleUnderItsClassName() = ruleNames.forEach { name ->
    val rule = assertNotNull(ruleSet.rules[RuleName(name)], name).invoke(Config.empty)
    assertEquals(RuleName(name), rule.ruleName)
  }

  @Test
  fun bundledConfigSwitchesEveryRuleOnUnderTheRuleSetId() {
    val bundled = assertNotNull(javaClass.getResource("/config/config.yml")).readText()
    assertTrue(bundled.startsWith("${ruleSet.id.value}:\n"), bundled)
    ruleNames.forEach { name -> assertTrue("\n  $name:\n    active: true\n" in bundled, name) }
  }
}
