package dev.marzahn.gloriana.ui.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.components.PronounFields
import dev.marzahn.gloriana.ui.components.UnheardCopy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.pronoun_empty
import dev.marzahn.gloriana.ui.resources.pronoun_objective_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_spoken
import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val PhoneWidth = 360.dp
private val HintGap = 16.dp
private const val LARGEST_FONT_SCALE = 2f
private const val HINT = "What each field's macro gives in prompts and greetings. A form left empty gives nothing."

private class ShownPronounForm(
  val label: String,
  val example: String,
  private val spoken: StringResource,
  private val spokenMacro: String,
) {
  fun field(owner: PronounOwner): SemanticsMatcher {
    val macro = if (owner == PronounOwner.Character) "char $spokenMacro" else spokenMacro
    return hasContentDescription(text(spoken, macro))
  }
}

private val ShownPronounForms = mapOf(
  PronounForm.Subjective to ShownPronounForm("Subject", "e.g. she", Res.string.pronoun_subjective_spoken, "sub"),
  PronounForm.Objective to ShownPronounForm("Object", "e.g. her", Res.string.pronoun_objective_spoken, "obj"),
  PronounForm.Possessive to
    ShownPronounForm("Possessive", "e.g. her", Res.string.pronoun_possessive_spoken, "poss"),
  PronounForm.PossessivePronoun to
    ShownPronounForm("Possessive, alone", "e.g. hers", Res.string.pronoun_possessive_pronoun_spoken, "poss p"),
  PronounForm.Reflexive to
    ShownPronounForm("Reflexive", "e.g. herself", Res.string.pronoun_reflexive_spoken, "ref"),
)

fun pronounField(owner: PronounOwner, form: PronounForm): SemanticsMatcher =
  ShownPronounForms.getValue(form).field(owner)

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.showPronounFields(owner: PronounOwner, pronouns: Pronouns, fontScale: Float = 1f): FontFamily {
  lateinit var mono: FontFamily
  setContent {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
      GlorianaTheme(WidthClass.Compact) {
        mono = GlorianaTheme.fonts.mono
        Box(Modifier.width(PhoneWidth)) { PronounFields(pronouns, owner, { _, _ -> }) }
      }
    }
  }
  return runOnIdle { mono }
}

private fun unheard(copy: String): SemanticsMatcher =
  SemanticsMatcher("unheard copy '$copy'") { it.config.getOrNull(UnheardCopy)?.text == copy }

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.node(matcher: SemanticsMatcher): SemanticsNode =
  onNode(matcher, useUnmergedTree = true).fetchSemanticsNode()

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.boundsOf(matcher: SemanticsMatcher): Rect = node(matcher).boundsInRoot

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.spokenTextsIn(field: SemanticsMatcher): List<String> {
  val nodes = onAllNodes(field, useUnmergedTree = true).fetchSemanticsNodes() +
    onAllNodes(hasAnyAncestor(field), useUnmergedTree = true).fetchSemanticsNodes()
  return nodes.flatMap { node ->
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map(AnnotatedString::text) +
      listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text)
  }.filter(String::isNotEmpty)
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.examplesIn(field: SemanticsMatcher, example: String): Int =
  onAllNodes(unheard(example) and hasAnyAncestor(field), useUnmergedTree = true).fetchSemanticsNodes().size

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.stateOf(field: SemanticsMatcher): String? =
  node(field).config.getOrNull(SemanticsProperties.StateDescription)

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow(owner: PronounOwner) {
  val mono = showPronounFields(owner, Pronouns())
  ShownPronounForms.forEach { (form, shown) ->
    val field = boundsOf(shown.field(owner))
    val label = boundsOf(unheard(shown.label))
    val helperNode = node(unheard(owner.macro(form)))
    val helper = helperNode.boundsInRoot
    assertCodeAlone(helperNode.config[UnheardCopy], owner.macro(form), mono)
    assertTrue(label.bottom <= field.top && helper.top >= field.bottom, "${shown.label} brackets its field")
    assertEquals(field.left, label.left)
    assertEquals(field.left, helper.left)
  }
  val lastHelper = boundsOf(unheard(owner.macro(PronounForm.Reflexive)))
  val hintGap = with(density) { HintGap.toPx() }
  assertEquals(hintGap, boundsOf(hasText(HINT)).top - lastHelper.bottom, "the hint sits 16 dp under the last helper")
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertEmptyFormsShowTheirExampleUnheardAndReadEmpty(owner: PronounOwner) {
  showPronounFields(owner, Pronouns(subject = "  ", objective = "her"))
  val empty = text(Res.string.pronoun_empty)
  listOf(PronounForm.Possessive, PronounForm.PossessivePronoun, PronounForm.Reflexive).forEach { form ->
    val shown = ShownPronounForms.getValue(form)
    val field = shown.field(owner)
    assertEquals(empty, stateOf(field))
    assertEquals(emptyList(), spokenTextsIn(field))
    assertEquals(1, examplesIn(field, shown.example))
  }
  val blank = pronounField(owner, PronounForm.Subjective)
  assertEquals(empty, stateOf(blank))
  assertEquals(0, examplesIn(blank, "e.g. she"))
  val set = pronounField(owner, PronounForm.Objective)
  assertEquals(null, stateOf(set))
  assertEquals(listOf("her"), spokenTextsIn(set))
  assertEquals(0, examplesIn(set, "e.g. her"))
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertPairsAtPhoneWidth(owner: PronounOwner) {
  showPronounFields(owner, Pronouns())
  assertEquals(topOf(owner, PronounForm.Subjective), topOf(owner, PronounForm.Objective))
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertStacksAtLargeFontScale(owner: PronounOwner) {
  showPronounFields(owner, Pronouns(), LARGEST_FONT_SCALE)
  assertTrue(topOf(owner, PronounForm.Objective) > topOf(owner, PronounForm.Subjective))
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.topOf(owner: PronounOwner, form: PronounForm): Float =
  boundsOf(pronounField(owner, form)).top
