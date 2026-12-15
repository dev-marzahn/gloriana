package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.jetbrains.compose.resources.StringResource

private const val TAP_PATIENCE_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
  waitUntil(timeoutMillis = TAP_PATIENCE_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
  waitFor(matcher)
  onAllNodes(matcher).onFirst().performClick()
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.tap(resource: StringResource) = tap(hasText(text(resource)) and hasClickAction())

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.tapScrolled(matcher: SemanticsMatcher) {
  waitFor(matcher)
  onAllNodes(matcher).onFirst().performScrollTo().performClick()
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.tapScrolled(resource: StringResource) = tapScrolled(hasText(text(resource)) and hasClickAction())

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.tapDestination(destination: StringResource) {
  val label = text(destination)
  tap((hasText(label) or hasContentDescription(label)) and hasClickAction())
}
