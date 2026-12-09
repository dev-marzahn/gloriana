package dev.marzahn.gloriana.logic.images

import kotlin.jvm.JvmInline

@JvmInline
value class AllowedWebImages(val remoteUrlByAssetUrl: Map<String, String>) {
  val isEmpty: Boolean get() = remoteUrlByAssetUrl.isEmpty()

  val size: Int get() = remoteUrlByAssetUrl.size

  operator fun get(assetUrl: String): String? = remoteUrlByAssetUrl[assetUrl]

  fun remoteUrls(): Collection<String> = remoteUrlByAssetUrl.values

  companion object {
    val Empty: AllowedWebImages = AllowedWebImages(emptyMap())
  }
}
