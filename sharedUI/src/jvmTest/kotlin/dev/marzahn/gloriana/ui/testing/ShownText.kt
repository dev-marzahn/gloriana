package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.text.TextLayoutResult
import dev.marzahn.gloriana.ui.components.UnheardCopy
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

private const val TEXT_PATIENCE_MILLIS = 10_000L

fun text(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.awaitText(text: String) =
  waitUntil(timeoutMillis = TEXT_PATIENCE_MILLIS) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.allRenderedTexts(): List<String> =
  onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
    .fetchSemanticsNodes()
    .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

fun hasUnheardCopy(copy: String): SemanticsMatcher =
  SemanticsMatcher("UnheardCopy == '$copy'") { it.config.getOrNull(UnheardCopy)?.text == copy }

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.textLayoutOf(text: String): TextLayoutResult =
  onAllNodes(hasText(text), useUnmergedTree = true).onFirst().fetchSemanticsNode().textLayout()

fun SemanticsNode.textLayout(): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  val answered = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) == true
  check(answered) { "No text layout result for node $id" }
  return layouts.single()
}
