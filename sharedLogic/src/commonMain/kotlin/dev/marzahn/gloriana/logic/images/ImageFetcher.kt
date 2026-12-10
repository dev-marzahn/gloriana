package dev.marzahn.gloriana.logic.images

import kotlinx.io.IOException

enum class ImageRefusalReason {
  ImagesDisabled,
  NotAllowed,
  NotHttps,
  PrivateAddress,
  SystemProxy,
  TooLarge,
  NotAnImage,
}

sealed interface ImageFetchResult {
  class Loaded(
    val bytes: ByteArray,
    val contentType: String,
  ) : ImageFetchResult

  data class Refused(val reason: ImageRefusalReason) : ImageFetchResult

  data object Failed : ImageFetchResult
}

internal class ImageHostRefused(val reason: ImageRefusalReason) : IOException("Image host refused: $reason")

class ImageFetcher(private val remote: RemoteImages) {
  suspend fun fetch(assetUrl: String, allowed: AllowedWebImages): ImageFetchResult {
    val remoteUrl = allowed[assetUrl] ?: return ImageFetchResult.Refused(ImageRefusalReason.NotAllowed)
    return remote.fetchDocumentImage(remoteUrl)
  }

  companion object {
    val ResponseHeaders: Map<String, String> = mapOf("X-Content-Type-Options" to "nosniff")
  }
}
