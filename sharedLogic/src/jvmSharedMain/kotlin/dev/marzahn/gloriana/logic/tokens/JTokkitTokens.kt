package dev.marzahn.gloriana.logic.tokens

import com.knuddels.jtokkit.Encodings
import com.knuddels.jtokkit.api.EncodingType
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

private const val CACHED_COUNTS = 10_000

internal actual val encodedTokensModule: Module = module {
  single { CountCache(CACHED_COUNTS) }
  single { JTokkitTokens(get()) } bind EncodedTokens::class
}

internal class JTokkitTokens(private val cache: CountCache) : EncodedTokens {
  private val registry = Encodings.newLazyEncodingRegistry()

  override fun count(text: String, encoding: TokenEncoding): Int =
    cache.getOrPut(CountKey.of(text, encoding)) { registry.getEncoding(encoding.type).countTokensOrdinary(text) }
}

private val TokenEncoding.type: EncodingType
  get() = when (this) {
    TokenEncoding.O200kBase -> EncodingType.O200K_BASE
    TokenEncoding.Cl100kBase -> EncodingType.CL100K_BASE
  }
