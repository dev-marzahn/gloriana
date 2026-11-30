package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.components.PronounFields
import dev.marzahn.gloriana.ui.components.pronounLabel
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.pronouns_hint
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.showPronounFields(owner: PronounOwner, pronouns: Pronouns) {
  setContent { GlorianaTheme(WidthClass.Compact) { PronounFields(pronouns, owner, { _, _ -> }) } }
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.textsShownIn(spokenForm: StringResource): List<String> {
  val field = hasContentDescription(text(spokenForm))
  val nodes = onAllNodes(field, useUnmergedTree = true).fetchSemanticsNodes() +
    onAllNodes(hasAnyAncestor(field), useUnmergedTree = true).fetchSemanticsNodes()
  return nodes.flatMap { node ->
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map(AnnotatedString::text) +
      listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text)
  }.filter(String::isNotEmpty)
}

private class PronounCopyShown(val labels: Map<PronounForm, AnnotatedString>, val hint: AnnotatedString)

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertMacrosAreCode(owner: PronounOwner) {
  lateinit var shown: PronounCopyShown
  setContent {
    shown = PronounCopyShown(
      PronounForm.entries.associateWith { pronounLabel(it, owner) },
      textWithCode(Res.string.pronouns_hint, owner.macro(PronounForm.Subjective)),
    )
  }
  waitForIdle()
  PronounForm.entries.forEach { assertCodeAlone(shown.labels.getValue(it), owner.macro(it)) }
  assertCodeAlone(shown.hint, owner.macro(PronounForm.Subjective))
}
