package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

private const val TEXT_PATIENCE_MILLIS = 10_000L

fun text(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.awaitText(text: String) =
  waitUntil(timeoutMillis = TEXT_PATIENCE_MILLIS) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
