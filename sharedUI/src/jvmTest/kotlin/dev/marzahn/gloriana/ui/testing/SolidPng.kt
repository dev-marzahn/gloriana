package dev.marzahn.gloriana.ui.testing

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

internal fun solidPngBytes(sidePx: Int, argb: Int): ByteArray {
  val bitmap = Bitmap().apply {
    allocN32Pixels(sidePx, sidePx)
    erase(argb)
  }
  return checkNotNull(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)).bytes
}
