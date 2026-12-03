package dev.marzahn.gloriana.logic.variables

import dev.marzahn.gloriana.logic.storage.ChatVariableRemoval
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.variables.storage.ChatVariableRemovals
import dev.marzahn.gloriana.logic.variables.storage.VariableRowWrites
import org.koin.dsl.bind
import org.koin.dsl.module

val variablesModule = module {
  single { get<GlorianaDatabase>().variableDao() }
  single { VariableRowWrites(get(), get(), get(), get(), get(), get()) }
  single { ChatVariableRemovals(get(), get()) } bind ChatVariableRemoval::class
  single { VariableRepository(get(), get()) }
}
