package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.text.AnnotatedString

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.heldClick(matcher: SemanticsMatcher): () -> Unit {
  val click = checkNotNull(
    onAllNodes(matcher).onFirst().fetchSemanticsNode().config[SemanticsActions.OnClick].action,
  )
  return { val _ = click() }
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.heldTyping(matcher: SemanticsMatcher): (String) -> Unit {
  val setText = checkNotNull(
    onAllNodes(matcher).onFirst().fetchSemanticsNode().config[SemanticsActions.SetText].action,
  )
  return { typed -> val _ = setText(AnnotatedString(typed)) }
}
