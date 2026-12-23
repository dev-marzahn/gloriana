package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction

fun sliderNamed(name: String): SemanticsMatcher =
  hasContentDescription("$name,", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

fun sliderShowing(name: String, state: String): SemanticsMatcher =
  sliderNamed(name) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

fun SemanticsNodeInteraction.setProgress(value: Float): SemanticsNodeInteraction =
  performSemanticsAction(SemanticsActions.SetProgress) { val _ = it(value) }
