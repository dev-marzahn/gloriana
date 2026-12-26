package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.keys.HeaderName
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.logic.keys.OpenResult
import dev.marzahn.gloriana.logic.keys.SealResult
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.keys.SecretSlot
import kotlin.uuid.Uuid

internal sealed interface SecretSource {
  class Typed(val value: String) : SecretSource

  class Stored(val slot: SecretSlot, val secret: SealedSecret) : SecretSource
}

internal class SourcedHeader(val name: String, val source: SecretSource)

internal class SecretSources(val key: SecretSource?, val headers: List<SourcedHeader>) {
  val holdsAny: Boolean get() = key != null || headers.isNotEmpty()

  fun sourceOf(kept: HeaderValueInput.Kept): SecretSource? = headers.firstOrNull { it.name == kept.storedName }?.source
}

internal fun Connection.secretSources(): SecretSources = SecretSources(
  key = key?.let { SecretSource.Stored(SecretSlot.ApiKey(id), it) },
  headers = headers.map { SourcedHeader(it.name, SecretSource.Stored(headerSlot(id, it.name), it.value)) },
)

internal fun ConnectionDraft.secretSources(stored: Connection?): SecretSources {
  val storedSources = stored?.secretSources()
  return SecretSources(
    key = when (key) {
      KeyInput.Kept -> storedSources?.key
      KeyInput.Removed -> null
      is KeyInput.Entered -> SecretSource.Typed(key.value)
    },
    headers = headers.mapNotNull { header ->
      val source = when (val input = header.value) {
        is HeaderValueInput.Entered -> SecretSource.Typed(input.value)
        is HeaderValueInput.Kept -> storedSources?.sourceOf(input)
      }
      source?.let { SourcedHeader(header.name, it) }
    },
  )
}

internal suspend inline fun KeyVault.sealConnection(
  id: Uuid,
  fields: ConnectionFields,
  sources: SecretSources,
  refuse: (ConnectionSaveResult) -> Nothing,
): Connection = Connection(
  id,
  fields,
  key = sources.key?.let { sealInto(SecretSlot.ApiKey(id), it, ConnectionProblem.KeyMissing, refuse) },
  headers = sources.headers.mapIndexed { index, header ->
    val missing = ConnectionProblem.HeaderValueMissing(index)
    CustomHeader(header.name, sealInto(headerSlot(id, header.name), header.source, missing, refuse))
  },
)

private suspend inline fun KeyVault.sealInto(
  slot: SecretSlot,
  source: SecretSource,
  missing: ConnectionProblem,
  refuse: (ConnectionSaveResult) -> Nothing,
): SealedSecret {
  if (source is SecretSource.Stored && source.slot == slot) return source.secret
  val value = valueOf(
    source,
    missing = { refuse(ConnectionSaveResult.Refused(setOf(missing))) },
    blocked = { why -> refuse(ConnectionSaveResult.Blocked(why)) },
  )
  return when (val sealed = seal(slot, value)) {
    is SealResult.Sealed -> sealed.secret
    SealResult.NeedsPassphrase -> refuse(ConnectionSaveResult.NeedsPassphrase)
    is SealResult.Blocked -> refuse(ConnectionSaveResult.Blocked(sealed.why))
  }
}

internal suspend inline fun KeyVault.valueOf(
  source: SecretSource,
  missing: () -> Nothing,
  blocked: (KeysBlocked) -> Nothing,
): String = when (source) {
  is SecretSource.Typed -> source.value
  is SecretSource.Stored -> when (val opened = open(source.slot, source.secret)) {
    is OpenResult.Opened -> opened.value
    OpenResult.Missing -> missing()
    is OpenResult.Blocked -> blocked(opened.why)
  }
}

private fun headerSlot(id: Uuid, name: String) = SecretSlot.HeaderValue(id, HeaderName.of(name))
