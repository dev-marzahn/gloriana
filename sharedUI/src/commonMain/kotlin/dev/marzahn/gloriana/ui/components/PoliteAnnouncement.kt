package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun PoliteAnnouncement(text: String?, modifier: Modifier = Modifier, event: Any? = text) {
  if (text != null) {
    key(event) {
      Box(
        modifier.size(0.dp).semantics {
          liveRegion = LiveRegionMode.Polite
          contentDescription = text
        },
      )
    }
  }
}
