package dev.marzahn.gloriana.ui.personas

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.testing.assertMacrosAreCode
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class PersonaPronounFieldTest {
  @Test
  fun thePersonaMacrosInLabelsAndHintAreCode() = runComposeUiTest {
    assertMacrosAreCode(PronounOwner.Persona)
  }
}
