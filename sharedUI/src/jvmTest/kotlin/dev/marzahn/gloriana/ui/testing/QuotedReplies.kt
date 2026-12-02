package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import kotlin.test.assertTrue

const val QUOTED_MESSAGE = "The key ••• is not valid."
const val QUOTED_BODY = """{"error":{"message":"$QUOTED_MESSAGE","code":"invalid_api_key"}}"""

val quotingErrors: List<ModelApiError> = listOf(
  ModelApiError.KeyRejected(401, QUOTED_BODY),
  ModelApiError.RateLimited(QUOTED_BODY, retryAfterSeconds = null),
  ModelApiError.HostError(500, QUOTED_BODY),
)

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertReadsWholeQuote() {
  val read = onNodeWithText(QUOTED_MESSAGE, substring = true).fetchSemanticsNode().config[SemanticsProperties.Text]
  assertTrue(read.single().text.contains("\"$QUOTED_MESSAGE\""), "Read as: $read")
}
