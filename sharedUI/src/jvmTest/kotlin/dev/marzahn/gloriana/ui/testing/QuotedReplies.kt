package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import dev.marzahn.gloriana.logic.connection.api.HostErrorBody
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import kotlin.test.assertTrue

const val QUOTED_MESSAGE = "The key ••• is not valid."

val quotedBody = HostErrorBody(
  text = """{"error":{"message":"$QUOTED_MESSAGE","code":"invalid_api_key"}}""",
  message = QUOTED_MESSAGE,
)

val quotingErrors: List<ModelApiError> = listOf(
  ModelApiError.KeyRejected(401, quotedBody),
  ModelApiError.RateLimited(quotedBody, retryAfterSeconds = null),
  ModelApiError.HostError(500, quotedBody),
)

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertReadsWholeQuote() {
  val read = onNodeWithText(QUOTED_MESSAGE, substring = true).fetchSemanticsNode().config[SemanticsProperties.Text]
  assertTrue(read.single().text.contains("\"$QUOTED_MESSAGE\""), "Read as: $read")
}
