package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString

private const val BULLET = "•"

internal val Bullets = OutputTransformation { replace(0, length, BULLET.repeat(length)) }

internal fun Modifier.readAloudAsBullets(state: TextFieldState): Modifier =
  semantics { editableText = AnnotatedString(BULLET.repeat(state.text.length)) }
