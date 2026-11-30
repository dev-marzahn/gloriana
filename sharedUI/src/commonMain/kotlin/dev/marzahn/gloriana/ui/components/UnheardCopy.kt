package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString

internal val UnheardCopy = SemanticsPropertyKey<AnnotatedString>("UnheardCopy")

internal fun Modifier.unheard(copy: AnnotatedString): Modifier = clearAndSetSemantics { this[UnheardCopy] = copy }
