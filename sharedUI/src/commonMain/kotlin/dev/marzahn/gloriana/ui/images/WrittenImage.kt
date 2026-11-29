package dev.marzahn.gloriana.ui.images

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.compose.AsyncImage
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.ui.components.ImageNotLoaded
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.koin.compose.koinInject

private val MaxImageHeight = 320.dp

@Composable
fun WrittenImage(url: String, alt: String, modifier: Modifier = Modifier) {
  val loading: ImageLoading = koinInject()
  val loader: ImageLoader = koinInject()
  val allowed by loading.allowed.collectAsStateWithLifecycle(false)
  var failed by remember(url, allowed) { mutableStateOf(false) }
  if (!allowed || failed) return ImageNotLoaded(alt, modifier)
  AsyncImage(
    url,
    alt.ifBlank { null },
    loader,
    modifier.heightIn(max = MaxImageHeight).clip(GlorianaTheme.shapes.control),
    onError = { failed = true },
    contentScale = ContentScale.Fit,
  )
}
