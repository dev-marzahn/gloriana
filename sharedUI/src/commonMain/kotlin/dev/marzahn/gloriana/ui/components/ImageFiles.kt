package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private const val CACHE_MAX_BYTES = 16L * 1024L * 1024L
private const val BYTES_PER_PIXEL = 4L

expect fun decodeImageFile(path: String, maxSidePx: Int): ImageBitmap?

expect fun decodeImageBytes(bytes: ByteArray, maxSidePx: Int): ImageBitmap?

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

private sealed interface DecodeOutcome {
  data class Decoded(val bitmap: ImageBitmap) : DecodeOutcome

  data object Undecodable : DecodeOutcome

  data object TransientFailure : DecodeOutcome
}

@Composable
fun rememberImageFile(path: String?, maxSidePx: Int): State<ImageLoad> =
  rememberCachedImage(path, maxSidePx) { key ->
    decodeImageFile(key, maxSidePx)?.let(DecodeOutcome::Decoded) ?: DecodeOutcome.Undecodable
  }

@Composable
fun rememberRemoteImage(
  url: String?,
  maxSidePx: Int,
  fetch: suspend (String) -> ByteArray?,
): State<ImageLoad> = rememberCachedImage(url, maxSidePx) { key ->
  val bytes = fetch(key) ?: return@rememberCachedImage DecodeOutcome.TransientFailure
  decodeImageBytes(bytes, maxSidePx)?.let(DecodeOutcome::Decoded) ?: DecodeOutcome.Undecodable
}

@Composable
private fun rememberCachedImage(
  key: String?,
  maxSidePx: Int,
  decoding: CoroutineDispatcher = Dispatchers.IO,
  decode: suspend (String) -> DecodeOutcome,
): State<ImageLoad> {
  val currentDecode by rememberUpdatedState(decode)
  val state = remember(key, maxSidePx) {
    val initial = if (key == null) ImageLoad.Missing else DecodedImageCache.get(key, maxSidePx) ?: ImageLoad.Loading
    mutableStateOf(initial)
  }
  LaunchedEffect(key, maxSidePx) {
    if (key != null && state.value is ImageLoad.Loading) {
      val cached = DecodedImageCache.get(key, maxSidePx)
      if (cached != null) {
        state.value = cached
      } else {
        when (val outcome = withContext(decoding) { currentDecode(key) }) {
          is DecodeOutcome.Decoded -> {
            DecodedImageCache.putDecoded(key, maxSidePx, outcome.bitmap)
            state.value = ImageLoad.Ready(outcome.bitmap)
          }
          DecodeOutcome.Undecodable -> {
            DecodedImageCache.putFailed(key)
            state.value = ImageLoad.Missing
          }
          DecodeOutcome.TransientFailure -> state.value = ImageLoad.Missing
        }
      }
    }
  }
  return state
}
