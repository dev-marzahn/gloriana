package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.Alignment

fun LookMotion.expandIn(from: Alignment.Vertical = Alignment.Bottom): EnterTransition =
  fadeIn(fade { default }) + expandVertically(spatial.default.spec(), expandFrom = from)

fun LookMotion.collapseOut(towards: Alignment.Vertical = Alignment.Bottom): ExitTransition =
  fadeOut(fade { default }) + shrinkVertically(spatial.default.spec(), shrinkTowards = towards)

fun LookMotion.fadeInLayout(): EnterTransition = fadeIn(fade { default })

fun LookMotion.fadeOutLayout(): ExitTransition = fadeOut(fade { default })

fun LookMotion.crossfadeLayout(): ContentTransform =
  ContentTransform(fadeInLayout(), fadeOutLayout(), sizeTransform = SizeTransform { _, _ -> spatial.default.spec() })

fun LookMotion.resizeUnclipped(): SizeTransform = SizeTransform(clip = false) { _, _ -> spatial.default.spec() }

fun LookMotion.crossfadeControl(): ContentTransform = ContentTransform(
  fadeIn(fade { fast }),
  fadeOut(fade { fast }),
  sizeTransform = SizeTransform { _, _ -> spatial.fast.spec() },
)
