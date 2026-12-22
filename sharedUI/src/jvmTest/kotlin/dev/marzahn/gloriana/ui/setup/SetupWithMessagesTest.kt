package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SetupWithMessagesTest {
  @Test
  fun mediumSnackbarFollowsTheFootAndDropsToThePageBottomWithoutIt() = runComposeUiTest {
    val page = DpSize(720.dp, 600.dp)
    val messages = SnackbarHostState()
    val showStep = mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.of(page.width)) {
        LaunchedEffect(messages) { messages.showSnackbar("Saved", duration = SnackbarDuration.Indefinite) }
        Box(Modifier.size(page)) {
          SetupWithMessages(messages) {
            if (showStep.value) {
              SetupFrame(null, SetupFrameActions({}, {}, {}), nextButton({})) {}
            } else {
              Box(Modifier.size(page))
            }
          }
        }
      }
    }

    val snackbar = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    val aboveFoot = snackbar.getUnclippedBoundsInRoot()
    val next = onNodeWithText(text(Res.string.setup_next)).getUnclippedBoundsInRoot()
    assertEquals(aboveFoot.left, page.width - aboveFoot.right, "the message is centred on the page")
    assertTrue(aboveFoot.bottom <= next.top, "the message $aboveFoot covers the foot's button $next")

    runOnIdle { showStep.value = false }
    assertEquals(page.height, snackbar.getUnclippedBoundsInRoot().bottom)
  }
}
