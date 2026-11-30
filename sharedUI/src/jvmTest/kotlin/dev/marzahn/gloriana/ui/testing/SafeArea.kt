package dev.marzahn.gloriana.ui.testing

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea

@Composable
fun WithoutSystemBars(content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalSafeArea provides WindowInsets(0), content = content)
}
