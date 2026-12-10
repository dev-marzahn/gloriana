package dev.marzahn.gloriana.logic.images

private val PngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val JpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val Gif87aHeader = "GIF87a".encodeToByteArray()
private val Gif89aHeader = "GIF89a".encodeToByteArray()
private val RiffHeader = "RIFF".encodeToByteArray()
private val WebpBrand = "WEBP".encodeToByteArray()
private val BmpHeader = "BM".encodeToByteArray()
private val IcoHeader = byteArrayOf(0x00, 0x00, 0x01, 0x00)
private val FtypBox = "ftyp".encodeToByteArray()
private val AvifBrand = "avif".encodeToByteArray()
private val AvisBrand = "avis".encodeToByteArray()

private const val WEBP_BRAND_OFFSET = 8
private const val FTYP_OFFSET = 4
private const val AVIF_BRAND_OFFSET = 8
private const val BMP_HEADER_SIZE = 14
private const val BMP_SIZE_OFFSET = 2
private const val BMP_RESERVED_START = 6
private const val BMP_RESERVED_END = 9
private const val ICO_HEADER_SIZE = 6
private const val ICO_ENTRY_SIZE = 16
private const val ICO_COUNT_OFFSET = 4
private const val BYTE_MASK = 0xFF
private const val BITS_PER_BYTE = 8
private const val UINT32_BYTES = 4

internal fun sniffImageContentType(bytes: ByteArray): String? = when {
  bytes.matchesAt(0, PngHeader) -> "image/png"
  bytes.matchesAt(0, JpegHeader) -> "image/jpeg"
  bytes.matchesAt(0, Gif87aHeader) || bytes.matchesAt(0, Gif89aHeader) -> "image/gif"
  bytes.matchesAt(0, RiffHeader) && bytes.matchesAt(WEBP_BRAND_OFFSET, WebpBrand) -> "image/webp"
  isPlausibleBmp(bytes) -> "image/bmp"
  isPlausibleIco(bytes) -> "image/x-icon"
  bytes.matchesAt(FTYP_OFFSET, FtypBox) &&
    (bytes.matchesAt(AVIF_BRAND_OFFSET, AvifBrand) || bytes.matchesAt(AVIF_BRAND_OFFSET, AvisBrand)) -> "image/avif"
  else -> null
}

private fun isPlausibleBmp(bytes: ByteArray): Boolean {
  if (bytes.size < BMP_HEADER_SIZE || !bytes.matchesAt(0, BmpHeader)) return false
  val declaredSize = bytes.uint32Le(BMP_SIZE_OFFSET)
  val reservedZero = (BMP_RESERVED_START..BMP_RESERVED_END).all { bytes[it] == 0.toByte() }
  return declaredSize > BMP_HEADER_SIZE && reservedZero
}

private fun isPlausibleIco(bytes: ByteArray): Boolean {
  if (bytes.size < ICO_HEADER_SIZE || !bytes.matchesAt(0, IcoHeader)) return false
  val count = bytes.uint16Le(ICO_COUNT_OFFSET)
  return count > 0 && bytes.size >= ICO_HEADER_SIZE + count * ICO_ENTRY_SIZE
}

private fun ByteArray.uint16Le(offset: Int): Int =
  (this[offset].toInt() and BYTE_MASK) or ((this[offset + 1].toInt() and BYTE_MASK) shl BITS_PER_BYTE)

private fun ByteArray.uint32Le(offset: Int): Long =
  (0 until UINT32_BYTES).fold(0L) { acc, i ->
    acc or ((this[offset + i].toLong() and BYTE_MASK.toLong()) shl (i * BITS_PER_BYTE))
  }

private fun ByteArray.matchesAt(offset: Int, expected: ByteArray): Boolean =
  size >= offset + expected.size && expected.indices.all { this[offset + it] == expected[it] }
