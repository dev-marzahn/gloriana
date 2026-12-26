package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.ConnectionLibrary
import dev.marzahn.gloriana.logic.connection.GlobalModelSettings
import dev.marzahn.gloriana.logic.connection.HeaderDraft
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.connection.withFields
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.stubhost.stubModelIds
import dev.marzahn.gloriana.stubhost.stubModelNames
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class ProbeHarness(directory: Path, oneTimeoutSecond: Duration = 1.seconds) : AutoCloseable {
  val stub = StubHostReplies(directory, oneTimeoutSecond = oneTimeoutSecond)
  val library = ConnectionLibrary(directory.resolve("library"))
  val settings = GlobalModelSettings(library.settings)

  fun probe(vault: KeyVault = library.vault): ConnectionProbe =
    VaultConnectionProbe(vault, settings, stub.replies, stub.calls)

  fun listedModels(format: ApiFormat): ProbeResult<List<HostModel>> = ProbeResult.Done(
    stubModelIds.zip(stubModelNames(anthropicListing = format == ApiFormat.AnthropicMessages)) { id, name ->
      HostModel(id, name, contextSize = null)
    },
  )

  fun draftFor(
    format: ApiFormat,
    mode: String,
    key: KeyInput = KeyInput.Entered(TEST_KEY),
    headers: List<HeaderDraft> = emptyList(),
    fields: (ConnectionFields) -> ConnectionFields = { it },
  ): ConnectionDraft = draft(baseUrl = stub.host.baseUrl(mode), key = key, headers = headers)
    .withFields { fields(it.copy(format = format)) }

  override fun close() {
    stub.close()
    library.close()
  }
}
