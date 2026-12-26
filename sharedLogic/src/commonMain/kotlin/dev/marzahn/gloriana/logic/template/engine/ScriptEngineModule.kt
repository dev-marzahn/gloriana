package dev.marzahn.gloriana.logic.template.engine

import org.koin.dsl.module

val scriptEngineModule = module {
  single<ScriptEngine> { QuickJsScriptEngine() }
}
