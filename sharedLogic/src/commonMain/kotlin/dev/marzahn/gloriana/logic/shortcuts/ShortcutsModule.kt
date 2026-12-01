package dev.marzahn.gloriana.logic.shortcuts

import org.koin.dsl.module

val shortcutsModule = module {
  single { ShortcutButtons(get()) }
}
