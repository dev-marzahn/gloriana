package dev.marzahn.gloriana.ui.personas

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow
import dev.marzahn.gloriana.ui.testing.assertEmptyFormsShowTheirExampleUnheardAndReadEmpty
import dev.marzahn.gloriana.ui.testing.assertPairsAtPhoneWidth
import dev.marzahn.gloriana.ui.testing.assertStacksAtLargeFontScale
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PersonaPronounFieldTest {
  @Test
  fun emptyFormsShowTheirExampleUnheardAndReadEmptyWhileASetOneShowsItsValue() = runComposeUiTest {
    assertEmptyFormsShowTheirExampleUnheardAndReadEmpty(PronounOwner.Persona)
  }

  @Test
  fun eachFieldShowsItsFormAboveAndItsPersonaMacroAsCodeBelow() = runComposeUiTest {
    assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow(PronounOwner.Persona)
  }

  @Test
  fun subjectAndObjectPairAtPhoneWidth() = runComposeUiTest {
    assertPairsAtPhoneWidth(PronounOwner.Persona)
  }

  @Test
  fun theFieldsStackAtTheLargestFontScale() = runComposeUiTest {
    assertStacksAtLargeFontScale(PronounOwner.Persona)
  }
}
