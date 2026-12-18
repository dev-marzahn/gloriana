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
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SetupWithMessagesTest {
  @Test
  fun mediumSnackbarFollowsTheFootAndDropsToThePageBottomWithoutIt() = runComposeUiTest {
    val messages = SnackbarHostState()
    val showStep = mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.of(720.dp)) {
        LaunchedEffect(messages) { messages.showSnackbar("Saved", duration = SnackbarDuration.Indefinite) }
        Box(Modifier.size(720.dp, 600.dp)) {
          SetupWithMessages(messages) {
            if (showStep.value) {
              SetupFrame(null, SetupFrameActions({}, {}, {}), nextButton({})) {}
            } else {
              Box(Modifier.size(720.dp, 600.dp))
            }
          }
        }
      }
    }

    val snackbar = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    val aboveFoot = snackbar.getUnclippedBoundsInRoot()
    assertEquals(120.dp, aboveFoot.left)
    assertEquals(600.dp, aboveFoot.right)
    assertEquals(520.dp, aboveFoot.bottom)

    runOnIdle { showStep.value = false }
    assertEquals(600.dp, snackbar.getUnclippedBoundsInRoot().bottom)
  }
}
