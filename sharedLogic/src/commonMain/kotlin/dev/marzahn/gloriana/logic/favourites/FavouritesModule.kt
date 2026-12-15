package dev.marzahn.gloriana.logic.favourites

import org.koin.dsl.module

val favouritesModule = module {
  single { FavouriteRepository(get(), get(), get()) }
}
