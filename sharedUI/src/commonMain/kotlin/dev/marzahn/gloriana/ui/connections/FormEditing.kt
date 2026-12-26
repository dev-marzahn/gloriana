package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.focus.FocusRequester
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SamplerRange
import dev.marzahn.gloriana.ui.components.PageAnswer

class FormEditing(
  val page: ConnectionPageState.Shown,
  private val focus: FocusRequesters,
  private val onIntent: (PageIntent) -> Unit,
) {
  val form: ConnectionForm get() = page.form

  val enabled: Boolean get() = page.canEdit

  val answer: PageAnswer get() = PageAnswer.Later(page.refusedEdits)

  fun error(field: FormField): FieldError? = page.errors[field]

  fun focus(field: FormField): FocusRequester = focus.of(field)

  fun edit(field: FormField, change: (ConnectionForm) -> ConnectionForm) = onIntent(PageIntent.Edit(field, change))

  fun typeSampler(sampler: Sampler, text: String, range: SamplerRange) =
    onIntent(PageIntent.TypeSampler(sampler, text, range))

  fun unlock() = onIntent(PageIntent.Unlock)

  fun toggle(change: (ConnectionForm) -> ConnectionForm) = onIntent(PageIntent.Toggle(change))

  fun addHeader(): Int {
    val header = form.newHeader()
    toggle(header::addedTo)
    return header.id
  }

  fun openModelList() = onIntent(PageIntent.OpenModelList)
}
