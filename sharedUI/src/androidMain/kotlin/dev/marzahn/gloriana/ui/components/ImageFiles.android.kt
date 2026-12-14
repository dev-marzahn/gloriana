package dev.marzahn.gloriana.ui.components

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

actual fun decodeImageFile(path: String, maxSidePx: Int): ImageBitmap? {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(path, bounds)
  val sample = sampleSize(bounds, maxSidePx) ?: return null
  val options = BitmapFactory.Options().apply { inSampleSize = sample }
  return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}

actual fun decodeImageBytes(bytes: ByteArray, maxSidePx: Int): ImageBitmap? {
  val sample = if (bytes.isEmpty()) {
    null
  } else {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    sampleSize(bounds, maxSidePx)
  }
  return sample?.let {
    val options = BitmapFactory.Options().apply { inSampleSize = it }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
  }
}

private fun sampleSize(bounds: BitmapFactory.Options, maxSidePx: Int): Int? {
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
  var sample = 1
  while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSidePx) sample *= 2
  return sample
}
