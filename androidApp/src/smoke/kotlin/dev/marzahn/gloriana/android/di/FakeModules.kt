package dev.marzahn.gloriana.android.di

import dev.marzahn.gloriana.android.smoke.FakeModel
import dev.marzahn.gloriana.android.smoke.InventedAvatar
import dev.marzahn.gloriana.android.smoke.InventedLibrary
import dev.marzahn.gloriana.logic.connection.api.ModelHttpClients
import dev.marzahn.gloriana.logic.connection.api.modelHttpClient
import dev.marzahn.gloriana.logic.network.httpEngine
import okhttp3.Dns
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

internal fun fakeModules(): List<Module> = listOf(
  module {
    single<ModelHttpClients> {
      val client = modelHttpClient(httpEngine(Dns.SYSTEM) { addInterceptor(FakeModel) })
      ModelHttpClients { client }
    }
    single { InventedAvatar(androidContext().assets, get(), get()) }
    single { InventedLibrary(androidContext().assets, get(), get(), get(), get(), get()) }
  },
)
