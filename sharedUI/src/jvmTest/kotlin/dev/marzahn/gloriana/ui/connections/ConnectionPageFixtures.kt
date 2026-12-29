package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.ConnectionTemplate
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.state.UnsavedCopy

internal const val TEST_CUSTOM_BODY = """{"k":1}"""
internal const val TEST_SEED = 4711L

internal fun testConnectionPage(activity: PageActivity = PageActivity.Idle): ConnectionPageState.Shown {
  val form = ConnectionForm.of(ConnectionTemplate.OpenRouter).copy(
    name = "Work",
    baseUrl = "https://example.test/v1",
    key = KeyEdit.Entering,
    model = "gpt-test",
    samplers = SamplerTexts(mapOf(Sampler.Seed to TypedAmount("$TEST_SEED", lastValid = TEST_SEED))),
    timeout = "60",
    customBody = TEST_CUSTOM_BODY,
  )
  val idle = activity == PageActivity.Idle
  return ConnectionPageState.Shown(
    saved = null,
    isDefault = false,
    showDefaultMark = false,
    summaries = SummariesOnDelete.Unaffected,
    unsaved = UnsavedCopy.of(form) { a, b -> a == b },
    errors = FormErrors.None,
    secrets = SecretsState.Usable,
    activity = activity,
    work = ItemWork(),
    test = null,
    note = null,
    modelListNote = null,
    isIdle = idle,
    canEdit = idle,
    refusedEdits = 0,
  )
}
