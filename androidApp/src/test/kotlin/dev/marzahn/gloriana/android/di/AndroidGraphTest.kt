package dev.marzahn.gloriana.android.di

import androidx.lifecycle.SavedStateHandle
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.verify.verify
import kotlin.test.Test

class AndroidGraphTest {
  @OptIn(KoinExperimentalAPI::class)
  @Test
  fun everyDefinitionResolves() {
    androidAppModule.verify(extraTypes = listOf(SavedStateHandle::class))
  }
}
