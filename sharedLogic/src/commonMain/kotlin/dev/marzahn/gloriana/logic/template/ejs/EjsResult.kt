package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.variables.VariableChange

sealed interface EjsResult {
  val text: String

  data class Rendered(override val text: String, val writes: List<VariableChange>) : EjsResult

  data class Failed(override val text: String, val error: EjsError) : EjsResult
}

sealed interface EjsError {
  data class Threw(val message: String, val line: Int?) : EjsError

  data object FieldOutOfTime : EjsError

  data object GenerationOutOfTime : EjsError

  data object OutOfMemory : EjsError
}
