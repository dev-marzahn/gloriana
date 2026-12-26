package dev.marzahn.gloriana.android.di

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.app.ProblemLog
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.verify.definition
import org.koin.test.verify.injectedParameters
import org.koin.test.verify.verify
import kotlin.test.Test

class AndroidGraphTest {
  @OptIn(KoinExperimentalAPI::class)
  @Test
  fun everyDefinitionResolves() {
    androidAppModule.verify(
      extraTypes = listOf(SavedStateHandle::class),
      injections = injectedParameters(definition<ProblemLog>(Function2::class)),
    )
  }
}
