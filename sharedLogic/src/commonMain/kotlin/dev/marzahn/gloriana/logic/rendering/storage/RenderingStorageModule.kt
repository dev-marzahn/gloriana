package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.ChatRenderingFork
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RenderingStateRemoval
import org.koin.dsl.bind
import org.koin.dsl.module

internal val renderingStorageModule = module {
  single { get<GlorianaDatabase>().renderingStorageDao() }
  single { TierOverrideRepository(get(), get(), get(), get(), get()) }
  single { BlockStateRepository(get(), get(), get(), get()) }
  single { ChatScriptsAllowed(get(), get(), get(), get()) }
  single { RenderingStateRemovals(get(), get(), get(), get()) } bind RenderingStateRemoval::class
  single { ChatRenderingForks(get(), get()) } bind ChatRenderingFork::class
}
