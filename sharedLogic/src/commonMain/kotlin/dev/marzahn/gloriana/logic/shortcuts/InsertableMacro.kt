package dev.marzahn.gloriana.logic.shortcuts

import dev.marzahn.gloriana.logic.prompt.macros.MacroMeaning
import dev.marzahn.gloriana.logic.prompt.macros.MacroTable
import dev.marzahn.gloriana.logic.prompt.macros.v1Macros

class InsertableMacro(val name: String, val written: String, val meaning: MacroMeaning)

internal fun MacroTable.insertable(): List<InsertableMacro> =
  rows.map { InsertableMacro(it.name, it.written, it.meaning) }

val insertableMacros: List<InsertableMacro> = v1Macros.insertable()
