package dev.marzahn.gloriana.android

import android.app.Application
import dev.marzahn.gloriana.android.di.androidAppModule
import dev.marzahn.gloriana.android.di.fakeModules
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.ui.di.scopePerViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class GlorianaApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    val koin = startKoin {
      scopePerViewModel()
      androidContext(this@GlorianaApplication)
      modules(listOf(androidAppModule) + fakeModules())
    }.koin
    reconcilePersistedAppearance(
      context = this,
      appearances = koin.get(),
      scope = koin.get<ApplicationScope>(),
    )
  }
}
