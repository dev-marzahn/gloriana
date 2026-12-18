package dev.marzahn.gloriana.logic.di

import dev.marzahn.gloriana.logic.app.problemLogModule
import dev.marzahn.gloriana.logic.app.shippedDefaultsModule
import dev.marzahn.gloriana.logic.assets.assetsModule
import dev.marzahn.gloriana.logic.bulkimport.bulkImportModule
import dev.marzahn.gloriana.logic.characters.charactersModule
import dev.marzahn.gloriana.logic.chat.chatsModule
import dev.marzahn.gloriana.logic.connection.api.modelApiModule
import dev.marzahn.gloriana.logic.connection.connectionsModule
import dev.marzahn.gloriana.logic.contextlog.contextLogModule
import dev.marzahn.gloriana.logic.debug.debugModule
import dev.marzahn.gloriana.logic.favourites.favouritesModule
import dev.marzahn.gloriana.logic.folders.foldersModule
import dev.marzahn.gloriana.logic.generation.generationModule
import dev.marzahn.gloriana.logic.images.imagesModule
import dev.marzahn.gloriana.logic.janitor.janitorModule
import dev.marzahn.gloriana.logic.keys.keysModule
import dev.marzahn.gloriana.logic.lorebook.lorebookModule
import dev.marzahn.gloriana.logic.personas.personasModule
import dev.marzahn.gloriana.logic.presets.presetsModule
import dev.marzahn.gloriana.logic.prompt.macros.macrosModule
import dev.marzahn.gloriana.logic.regexscripts.regexScriptsModule
import dev.marzahn.gloriana.logic.search.searchModule
import dev.marzahn.gloriana.logic.settings.settingsModule
import dev.marzahn.gloriana.logic.shortcuts.shortcutsModule
import dev.marzahn.gloriana.logic.storage.storageModule
import dev.marzahn.gloriana.logic.summary.summaryModule
import dev.marzahn.gloriana.logic.tasks.tasksModule
import dev.marzahn.gloriana.logic.tavo.tavoImportModule
import dev.marzahn.gloriana.logic.template.ejs.ejsModule
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
import dev.marzahn.gloriana.logic.tokens.tokensModule
import dev.marzahn.gloriana.logic.variables.variablesModule
import dev.marzahn.gloriana.logic.writing.writingModule
import org.koin.dsl.module

val logicModule = module {
  includes(
    problemLogModule,
    storageModule,
    assetsModule,
    settingsModule,
    debugModule,
    charactersModule,
    keysModule,
    connectionsModule,
    modelApiModule,
    imagesModule,
    presetsModule,
    personasModule,
    shippedDefaultsModule,
    tasksModule,
    chatsModule,
    contextLogModule,
    generationModule,
    macrosModule,
    shortcutsModule,
    tokensModule,
    scriptEngineModule,
    ejsModule,
    lorebookModule,
    variablesModule,
    summaryModule,
    writingModule,
    regexScriptsModule,
    tavoImportModule,
    bulkImportModule,
    janitorModule,
    foldersModule,
    favouritesModule,
    searchModule,
  )
}
