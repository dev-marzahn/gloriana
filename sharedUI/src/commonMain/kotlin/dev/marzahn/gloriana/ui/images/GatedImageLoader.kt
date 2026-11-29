package dev.marzahn.gloriana.ui.images

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.marzahn.gloriana.logic.images.RemoteImages
import okio.Buffer
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.module

private class ImageRefused(url: String) : Exception("An image address of ${url.length} characters was not loaded")

internal expect fun Scope.platformContext(): PlatformContext

internal val writtenImagesModule: Module = module {
  single { gatedImageLoader(platformContext(), get()) }
}

internal fun gatedImageLoader(context: PlatformContext, remote: RemoteImages): ImageLoader =
  ImageLoader.Builder(context)
    .components { add(GatedFetcherFactory(remote)) }
    .diskCache(null)
    .build()

private class GatedFetcherFactory(private val remote: RemoteImages) : Fetcher.Factory<Uri> {
  override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
    fetched(data.toString(), options)
  }

  private suspend fun fetched(url: String, options: Options): FetchResult {
    val bytes = remote.bytesOf(url) ?: throw ImageRefused(url)
    return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), null, DataSource.NETWORK)
  }
}
