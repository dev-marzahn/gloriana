package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.ui.presets.title
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_face
import dev.marzahn.gloriana.ui.resources.ic_forum
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.resources.log_ejs_failed
import dev.marzahn.gloriana.ui.resources.log_ejs_failed_at_line
import dev.marzahn.gloriana.ui.resources.log_ejs_field_out_of_time
import dev.marzahn.gloriana.ui.resources.log_ejs_out_of_memory
import dev.marzahn.gloriana.ui.resources.log_ejs_request_out_of_time
import dev.marzahn.gloriana.ui.resources.log_estimate
import dev.marzahn.gloriana.ui.resources.log_history_messages
import dev.marzahn.gloriana.ui.resources.log_kind_continue
import dev.marzahn.gloriana.ui.resources.log_kind_impersonate
import dev.marzahn.gloriana.ui.resources.log_kind_reply
import dev.marzahn.gloriana.ui.resources.log_kind_swipe
import dev.marzahn.gloriana.ui.resources.log_name_character_note
import dev.marzahn.gloriana.ui.resources.log_name_description
import dev.marzahn.gloriana.ui.resources.log_name_example_messages
import dev.marzahn.gloriana.ui.resources.log_name_new_chat
import dev.marzahn.gloriana.ui.resources.log_name_opening_turn
import dev.marzahn.gloriana.ui.resources.log_name_personality
import dev.marzahn.gloriana.ui.resources.log_name_scenario
import dev.marzahn.gloriana.ui.resources.log_origin_and_role
import dev.marzahn.gloriana.ui.resources.log_origin_character
import dev.marzahn.gloriana.ui.resources.log_origin_lorebook
import dev.marzahn.gloriana.ui.resources.log_origin_lorebook_at
import dev.marzahn.gloriana.ui.resources.log_origin_persona
import dev.marzahn.gloriana.ui.resources.log_origin_preset
import dev.marzahn.gloriana.ui.resources.log_origin_preset_entry
import dev.marzahn.gloriana.ui.resources.log_reason_key_rejected
import dev.marzahn.gloriana.ui.resources.log_reason_keys_not_ready
import dev.marzahn.gloriana.ui.resources.log_reason_not_sent
import dev.marzahn.gloriana.ui.resources.log_reason_refused
import dev.marzahn.gloriana.ui.resources.log_reason_timeout
import dev.marzahn.gloriana.ui.resources.log_role_assistant
import dev.marzahn.gloriana.ui.resources.log_role_system
import dev.marzahn.gloriana.ui.resources.log_role_user
import dev.marzahn.gloriana.ui.resources.log_speaker_greeting
import dev.marzahn.gloriana.ui.resources.log_speaker_you
import dev.marzahn.gloriana.ui.resources.log_tokens
import dev.marzahn.gloriana.ui.resources.log_tokens_spoken_estimate
import dev.marzahn.gloriana.ui.resources.reason_host_error_unknown
import dev.marzahn.gloriana.ui.resources.reason_rate_limited
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.reason_unreachable
import dev.marzahn.gloriana.ui.text.grouped
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun marked(count: TokenCount): String = markedAs(count.kind, grouped(count.tokens))

@Composable
internal fun tokens(count: TokenCount): String =
  markedAs(count.kind, pluralStringResource(Res.plurals.log_tokens, count.tokens, grouped(count.tokens)))

@Composable
private fun markedAs(kind: CountKind, text: String): String = when (kind) {
  CountKind.Exact -> text
  CountKind.Estimate -> stringResource(Res.string.log_estimate, text)
}

@Composable
internal fun spokenTokens(count: TokenCount): String {
  val plural = if (count.kind == CountKind.Estimate) Res.plurals.log_tokens_spoken_estimate else Res.plurals.log_tokens
  return pluralStringResource(plural, count.tokens, grouped(count.tokens))
}

@Composable
internal fun kindName(kind: RequestKind): String = stringResource(
  when (kind) {
    RequestKind.Reply -> Res.string.log_kind_reply
    RequestKind.Swipe -> Res.string.log_kind_swipe
    RequestKind.Continue -> Res.string.log_kind_continue
    RequestKind.Impersonate -> Res.string.log_kind_impersonate
  },
)

@Composable
internal fun reason(failure: RequestFailure): String = stringResource(
  when (failure) {
    RequestFailure.Unreachable -> Res.string.reason_unreachable
    RequestFailure.Timeout -> Res.string.log_reason_timeout
    RequestFailure.KeyRejected -> Res.string.log_reason_key_rejected
    RequestFailure.RateLimited -> Res.string.reason_rate_limited
    RequestFailure.HostError -> Res.string.reason_host_error_unknown
    RequestFailure.NotSent -> Res.string.log_reason_not_sent
    RequestFailure.KeysNotReady -> Res.string.log_reason_keys_not_ready
    RequestFailure.Refused -> Res.string.log_reason_refused
    RequestFailure.GlorianaProblem -> Res.string.reason_unexpected
  },
)

@Composable
internal fun rowName(row: PromptRow.Section): String = when (val origin = row.origin) {
  is LogOrigin.PresetEntry -> origin.name
  LogOrigin.NewChat -> stringResource(Res.string.log_name_new_chat)
  LogOrigin.OpeningTurn -> stringResource(Res.string.log_name_opening_turn)
  is LogOrigin.Character -> stringResource(origin.part.label)
  is LogOrigin.Persona -> origin.name
  is LogOrigin.Wrapper -> stringResource(origin.prompt.title)
  is LogOrigin.Lorebook -> origin.name
  is LogOrigin.MarkedLore -> origin.entry
}

@Composable
internal fun ejsErrorLine(error: EjsError): String = when (error) {
  is EjsError.Threw -> when (val line = error.line) {
    null -> stringResource(Res.string.log_ejs_failed, error.message)
    else -> stringResource(Res.string.log_ejs_failed_at_line, error.message, line)
  }
  EjsError.FieldOutOfTime -> stringResource(Res.string.log_ejs_field_out_of_time)
  EjsError.GenerationOutOfTime -> stringResource(Res.string.log_ejs_request_out_of_time)
  EjsError.OutOfMemory -> stringResource(Res.string.log_ejs_out_of_memory)
}

@Composable
internal fun originLine(row: PromptRow): OriginLine = when (row) {
  is PromptRow.History -> OriginLine(
    Res.drawable.ic_forum,
    pluralStringResource(Res.plurals.log_history_messages, row.messages.size, row.messages.size),
  )
  is PromptRow.Section -> {
    val origin = row.origin
    val label = when (origin) {
      is LogOrigin.PresetEntry -> stringResource(Res.string.log_origin_preset_entry)
      LogOrigin.NewChat, LogOrigin.OpeningTurn, is LogOrigin.Wrapper -> stringResource(Res.string.log_origin_preset)
      is LogOrigin.Character -> stringResource(Res.string.log_origin_character)
      is LogOrigin.Persona -> stringResource(Res.string.log_origin_persona)
      is LogOrigin.Lorebook -> stringResource(Res.string.log_origin_lorebook)
      is LogOrigin.MarkedLore -> stringResource(Res.string.log_origin_lorebook_at, origin.marker)
    }
    val withRole = if (origin.namesItsRole) {
      stringResource(Res.string.log_origin_and_role, label, roleName(row.role))
    } else {
      label
    }
    OriginLine(origin.icon, withRole)
  }
}

private val LogOrigin.Placed.icon: DrawableResource
  get() = when (this) {
    is LogOrigin.PresetEntry, LogOrigin.NewChat, LogOrigin.OpeningTurn, is LogOrigin.Wrapper ->
      Res.drawable.ic_view_list
    is LogOrigin.Character -> Res.drawable.ic_face
    is LogOrigin.Persona -> Res.drawable.ic_person
    is LogOrigin.Lorebook, is LogOrigin.MarkedLore -> Res.drawable.ic_menu_book
  }

private val LogOrigin.Placed.namesItsRole: Boolean
  get() = when (this) {
    is LogOrigin.PresetEntry, LogOrigin.NewChat, LogOrigin.OpeningTurn, is LogOrigin.Wrapper,
    is LogOrigin.Lorebook, is LogOrigin.MarkedLore,
    -> true
    is LogOrigin.Character -> part == CharacterPart.CharacterNote
    is LogOrigin.Persona -> false
  }

@Composable
internal fun speaker(message: LoggedSection, characterName: String): String = when {
  message.origin is LogOrigin.Greeting -> stringResource(Res.string.log_speaker_greeting)
  message.role == SectionRole.User -> stringResource(Res.string.log_speaker_you)
  else -> characterName
}

@Composable
private fun roleName(role: SectionRole): String = stringResource(
  when (role) {
    SectionRole.System -> Res.string.log_role_system
    SectionRole.User -> Res.string.log_role_user
    SectionRole.Assistant -> Res.string.log_role_assistant
  },
)

private val CharacterPart.label: StringResource
  get() = when (this) {
    CharacterPart.Description -> Res.string.log_name_description
    CharacterPart.Personality -> Res.string.log_name_personality
    CharacterPart.Scenario -> Res.string.log_name_scenario
    CharacterPart.ExampleMessages -> Res.string.log_name_example_messages
    CharacterPart.CharacterNote -> Res.string.log_name_character_note
  }
