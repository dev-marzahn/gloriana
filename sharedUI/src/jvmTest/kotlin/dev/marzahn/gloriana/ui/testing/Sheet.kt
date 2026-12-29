package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher

private const val SHEET_PANE_TITLE = "Navigation menu"

fun sheet(): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, SHEET_PANE_TITLE)
