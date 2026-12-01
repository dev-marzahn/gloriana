package dev.marzahn.gloriana.logic.template.engine

import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module

val scriptEngineModule = module {
  single<ScriptEngine> { QuickJsScriptEngine(Dispatchers.Default) }
}
