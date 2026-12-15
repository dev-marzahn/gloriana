package dev.marzahn.gloriana.logic.tags

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import org.koin.dsl.bind
import org.koin.dsl.module

val tagsModule = module {
  single { get<GlorianaDatabase>().tagDao() }
  single { TagWrites(get(), get(), get(), get(), get(), get()) } bind TagLinkStore::class
  single { TagRepository(get(), get()) }
}
