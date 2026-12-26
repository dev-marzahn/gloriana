package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to
import org.jetbrains.compose.resources.StringResource

fun backTo(destination: String): SemanticsMatcher =
  hasContentDescription(text(Res.string.back_to, destination)) and hasClickAction()

fun backTo(destination: StringResource): SemanticsMatcher = backTo(text(destination))
