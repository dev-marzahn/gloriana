package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import kotlin.time.Duration

enum class KeyContext { SavedKey, TypedKey, HeadersOnly, NoKey }

sealed interface HostProblem {
  val said: String?
    get() = null

  data object Unreachable : HostProblem

  data class Timeout(val seconds: Int) : HostProblem

  data class KeyRejected(val status: Int, override val said: String?) : HostProblem

  data class RateLimited(override val said: String?) : HostProblem

  data class HostError(val status: Int?, override val said: String?) : HostProblem

  data object PlainHttpToPublicHost : HostProblem

  data object LocalNetworkDenied : HostProblem

  data object BadAddress : HostProblem

  data object BadHeader : HostProblem

  data object StreamNotBoolean : HostProblem

  data object Unexpected : HostProblem
}

data class HostFailure(val problem: HostProblem, val keys: KeyContext)

enum class KeysProblem { KeychainUnavailable, Unreadable }

enum class KeysNeed { Unlock, Passphrase }

sealed interface PageNote {
  sealed interface BlockedSend : PageNote

  data class KeysBlockedSend(val problem: KeysProblem, val held: HeldSecrets) : BlockedSend

  data class KeysMissing(val held: HeldSecrets) : BlockedSend

  data class KeysBlockedSave(val problem: KeysProblem) : PageNote

  data class KeysNeededSave(val need: KeysNeed) : PageNote

  data class NotSaved(val failure: SaveFailure) : PageNote
}

sealed interface Refusal {
  sealed interface Shown : Refusal

  data class Host(val failure: HostFailure) : Shown

  data class Keys(val note: PageNote.BlockedSend) : Shown

  data object Locked : Refusal
}

class Probed(val keys: KeyContext, val timeoutSeconds: Int)

fun ModelApiError.refusal(probed: Probed): Refusal {
  val host = { problem: HostProblem -> Refusal.Host(HostFailure(problem, probed.keys)) }
  return when (this) {
    ModelApiError.Unreachable -> host(HostProblem.Unreachable)
    ModelApiError.Timeout -> host(HostProblem.Timeout(probed.timeoutSeconds))
    is ModelApiError.KeyRejected -> host(HostProblem.KeyRejected(status, hostMessage))
    is ModelApiError.RateLimited -> host(HostProblem.RateLimited(hostMessage))
    is ModelApiError.HostError -> host(HostProblem.HostError(status, hostMessage))
    ModelApiError.PlainHttpToPublicHost -> host(HostProblem.PlainHttpToPublicHost)
    ModelApiError.LocalNetworkDenied -> host(HostProblem.LocalNetworkDenied)
    ModelApiError.BadAddress -> host(HostProblem.BadAddress)
    ModelApiError.BadHeader -> host(HostProblem.BadHeader)
    ModelApiError.StreamNotBoolean -> host(HostProblem.StreamNotBoolean)
    ModelApiError.Unexpected -> host(HostProblem.Unexpected)
    is ModelApiError.KeysMissing -> Refusal.Keys(PageNote.KeysMissing(held))
    is ModelApiError.KeysNotOpened -> refusal()
  }
}

private fun ModelApiError.KeysNotOpened.refusal(): Refusal = when (why) {
  KeysBlocked.Locked -> Refusal.Locked
  KeysBlocked.Unavailable -> Refusal.Keys(PageNote.KeysBlockedSend(KeysProblem.KeychainUnavailable, held))
  KeysBlocked.Unreadable -> Refusal.Keys(PageNote.KeysBlockedSend(KeysProblem.Unreadable, held))
}

sealed interface TestOutcome {
  data class Passed(val took: Duration, val reply: String) : TestOutcome

  data class Failed(val failure: HostFailure) : TestOutcome
}

sealed interface ModelList {
  data object Asking : ModelList

  data class Listed(val models: List<HostModel>) : ModelList

  data class Failed(val refusal: Refusal.Shown) : ModelList
}

sealed interface ModelListNote {
  data object NoneListed : ModelListNote

  data class Failed(val failure: HostFailure) : ModelListNote
}

sealed interface PageActivity {
  data object Idle : PageActivity

  data object OpeningSaved : PageActivity

  data object Testing : PageActivity

  data class PickingModel(val list: ModelList) : PageActivity

  sealed interface Prompt : PageActivity

  data class SettingPassphrase(val entry: NewPassphraseEntry) : Prompt

  data class Unlocking(val prompt: UnlockPrompt, val then: AfterUnlock) : Prompt
}

sealed interface AfterUnlock {
  data object Save : AfterUnlock

  data object Test : AfterUnlock

  data object ModelList : AfterUnlock

  data object OnlyUnlock : AfterUnlock

  class Edit(val edit: PageIntent.Edit) : AfterUnlock
}

sealed interface ConnectionPageState {
  data object Loading : ConnectionPageState

  data object CouldNotLoad : ConnectionPageState

  data object Gone : ConnectionPageState

  data class Shown(
    val saved: Connection?,
    val isDefault: Boolean,
    val showDefaultMark: Boolean,
    val summaries: SummariesOnDelete,
    val unsaved: UnsavedCopy<ConnectionForm>,
    val errors: FormErrors,
    val secrets: SecretsState,
    val activity: PageActivity,
    val work: ItemWork,
    val test: TestOutcome?,
    val note: PageNote?,
    val modelListNote: ModelListNote?,
    val isIdle: Boolean,
    val canEdit: Boolean,
    val refusedEdits: Int,
  ) : ConnectionPageState {
    val form: ConnectionForm get() = unsaved.draft

    val canSave: Boolean get() = isIdle && (saved == null || unsaved.hasChanges)

    val showsOutcome: Boolean get() = test != null || note != null || work.notDeleted != null || work.notMadeDefault
  }
}
