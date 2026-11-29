package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.ConnectionProblem
import dev.marzahn.gloriana.logic.connection.api.ConnectionProbe
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.logic.connection.api.ProbeResult
import dev.marzahn.gloriana.logic.connection.api.ProbeWaives
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.update
import kotlin.time.TimeSource

internal class PageProbing(
  private val context: PageContext,
  private val probe: ConnectionProbe,
  private val onLocked: (AfterUnlock) -> Unit,
) {
  private val session = context.session

  fun test() {
    val page = context.idlePage() ?: return
    val draft = context.ready(page.form, ProbeWaives.test) ?: return
    val probed = Probed(page.form.keyContext, draft.fields.timeoutSeconds)
    context.launchWhenIdle({ it.copy(activity = PageActivity.Testing, note = null, test = null) }) {
      val started = TimeSource.Monotonic.markNow()
      val step = probe.test(draft, page.saved).step(
        probed,
        done = { reply ->
          { it.copy(activity = PageActivity.Idle, test = TestOutcome.Passed(started.elapsedNow(), reply)) }
        },
        failed = { refusal ->
          when (refusal) {
            is Refusal.Host -> { current ->
              current.copy(activity = PageActivity.Idle, test = TestOutcome.Failed(refusal.failure))
            }
            is Refusal.Keys -> { current -> current.copy(activity = PageActivity.Idle, note = refusal.note) }
          }
        },
      )
      when (step) {
        is ProbeStep.Show -> session.update(step.next)
        is ProbeStep.Refused -> context.showErrors(page.form.errorsOf(step.problems), page.form)
        ProbeStep.Locked -> onLocked(AfterUnlock.Test)
      }
    }
  }

  fun openModelList() = askForModels { it.isIdle }

  fun retryModelList() = askForModels { it.canRetryModelList }

  private fun askForModels(startable: (ConnectionSession) -> Boolean) {
    val page = context.pageWhen(startable) ?: return
    val draft = context.ready(page.form, ProbeWaives.modelList) ?: return
    val probed = Probed(page.form.keyContext, draft.fields.timeoutSeconds)
    val asking = PageActivity.PickingModel(ModelList.Asking)
    context.launchWhen(startable, { it.copy(activity = asking, modelListNote = null) }) {
      val step = probe.models(draft, page.saved).step(
        probed,
        done = { models ->
          if (models.isEmpty()) {
            { it.copy(activity = PageActivity.Idle, modelListNote = ModelListNote.NoneListed) }
          } else {
            { current ->
              current.copy(activity = PageActivity.PickingModel(ModelList.Listed(models)))
                .withUnsaved { it.withContextSizeFrom(models) }
            }
          }
        },
        failed = { refusal ->
          { current ->
            current.copy(
              activity = PageActivity.PickingModel(ModelList.Failed(refusal)),
              modelListNote = (refusal as? Refusal.Host)?.let { ModelListNote.Failed(it.failure) },
            )
          }
        },
      )
      when (step) {
        is ProbeStep.Show -> session.update { current ->
          if (current.activity == asking) step.next(current) else current
        }
        is ProbeStep.Refused -> context.showErrors(page.form.errorsOf(step.problems), page.form)
        ProbeStep.Locked -> if (session.value.activity == asking) onLocked(AfterUnlock.ModelList)
      }
    }
  }
}

private sealed interface ProbeStep {
  class Show(val next: (PageSession) -> PageSession) : ProbeStep

  class Refused(val problems: Set<ConnectionProblem>) : ProbeStep

  data object Locked : ProbeStep
}

private inline fun <T> ProbeResult<T>.step(
  probed: Probed,
  done: (T) -> (PageSession) -> PageSession,
  failed: (Refusal.Shown) -> (PageSession) -> PageSession,
): ProbeStep = when (this) {
  is ProbeResult.Done -> ProbeStep.Show(done(value))
  is ProbeResult.Refused -> ProbeStep.Refused(problems)
  is ProbeResult.Failed -> when (val refusal = error.refusal(probed)) {
    is Refusal.Shown -> ProbeStep.Show(failed(refusal))
    Refusal.Locked -> ProbeStep.Locked
  }
}

private class ContextSizeFromHost(private val models: List<HostModel>) : DraftEdit<ConnectionForm> {
  override fun applied(to: ConnectionForm) = to.withContextSizeFrom(models)
}

private fun UnsavedCopy<ConnectionForm>.withContextSizeFrom(models: List<HostModel>): UnsavedCopy<ConnectionForm> {
  val edit = ContextSizeFromHost(models)
  return if (edit.applied(draft) == draft) this else edited(edit)
}
