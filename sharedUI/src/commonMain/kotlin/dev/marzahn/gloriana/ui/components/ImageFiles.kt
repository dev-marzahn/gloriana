package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private const val CACHE_MAX_BYTES = 16L * 1024L * 1024L
private const val BYTES_PER_PIXEL = 4L

expect fun decodeImageFile(path: String, maxSidePx: Int): ImageBitmap?

sealed interface ImageLoad {
  data object Loading : ImageLoad

  data object Missing : ImageLoad

  data class Ready(val bitmap: ImageBitmap) : ImageLoad
}

private sealed interface CachedImage {
  data object Failed : CachedImage

  data class Decoded(val maxSidePx: Int, val bitmap: ImageBitmap, val bytes: Long) : CachedImage
}

private class ImageCacheState(
  val entries: Map<String, CachedImage> = emptyMap(),
  val totalBytes: Long = 0L,
) {
  fun lookup(path: String, maxSidePx: Int): Pair<ImageCacheState, ImageLoad?> {
    val entry = entries[path] ?: return this to null
    return when (entry) {
      CachedImage.Failed -> touch(path, entry) to ImageLoad.Missing
      is CachedImage.Decoded -> if (entry.maxSidePx >= maxSidePx) {
        touch(path, entry) to ImageLoad.Ready(entry.bitmap)
      } else {
        this to null
      }
    }
  }

  fun putDecoded(path: String, maxSidePx: Int, bitmap: ImageBitmap): ImageCacheState {
    val bytes = bitmap.width.toLong() * bitmap.height.toLong() * BYTES_PER_PIXEL
    if (bytes > CACHE_MAX_BYTES) return this
    val next = LinkedHashMap(entries)
    var size = totalBytes
    (next.remove(path) as? CachedImage.Decoded)?.let { size -= it.bytes }
    val iter = next.entries.iterator()
    while (size + bytes > CACHE_MAX_BYTES && iter.hasNext()) {
      val oldest = iter.next()
      (oldest.value as? CachedImage.Decoded)?.let { size -= it.bytes }
      iter.remove()
    }
    next[path] = CachedImage.Decoded(maxSidePx, bitmap, bytes)
    return ImageCacheState(next, size + bytes)
  }

  fun putFailed(path: String): ImageCacheState {
    val next = LinkedHashMap(entries)
    var size = totalBytes
    (next.remove(path) as? CachedImage.Decoded)?.let { size -= it.bytes }
    next[path] = CachedImage.Failed
    return ImageCacheState(next, size)
  }

  private fun touch(path: String, entry: CachedImage): ImageCacheState {
    val next = LinkedHashMap(entries)
    next.remove(path)
    next[path] = entry
    return ImageCacheState(next, totalBytes)
  }
}

private object DecodedImageCache {
  private val state = MutableStateFlow(ImageCacheState())

  fun get(path: String, maxSidePx: Int): ImageLoad? =
    state.updateAndClaim { current -> current.lookup(path, maxSidePx) }

  fun putDecoded(path: String, maxSidePx: Int, bitmap: ImageBitmap) {
    state.update { it.putDecoded(path, maxSidePx, bitmap) }
  }

  fun putFailed(path: String) {
    state.update { it.putFailed(path) }
  }
}

@Composable
fun rememberImageFile(path: String?, maxSidePx: Int): State<ImageLoad> {
  val state = remember(path, maxSidePx) {
    val initial = if (path == null) ImageLoad.Missing else DecodedImageCache.get(path, maxSidePx) ?: ImageLoad.Loading
    mutableStateOf(initial)
  }
  LaunchedEffect(path, maxSidePx) {
    if (path != null && state.value is ImageLoad.Loading) {
      val cached = DecodedImageCache.get(path, maxSidePx)
      if (cached != null) {
        state.value = cached
      } else {
        val decoded = withContext(Dispatchers.IO) { decodeImageFile(path, maxSidePx) }
        if (decoded != null) {
          DecodedImageCache.putDecoded(path, maxSidePx, decoded)
          state.value = ImageLoad.Ready(decoded)
        } else {
          DecodedImageCache.putFailed(path)
          state.value = ImageLoad.Missing
        }
      }
    }
  }
  return state
}
