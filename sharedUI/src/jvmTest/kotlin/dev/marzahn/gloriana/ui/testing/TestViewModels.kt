package dev.marzahn.gloriana.ui.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.instance.FactoryInstanceFactory
import org.koin.core.instance.InstanceFactory
import org.koin.core.instance.ResolutionContext
import org.koin.core.scope.Scope
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

class TestViewModels : ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()

  private val work: MutableSet<Job> = ConcurrentHashMap.newKeySet()

  fun <V : ViewModel> keep(viewModel: V): V {
    follow(viewModel)
    viewModelStore.put(Uuid.random().toString(), viewModel)
    return viewModel
  }

  @OptIn(KoinInternalApi::class)
  fun followAllBuiltBy(koin: Koin) {
    val registry = koin.instanceRegistry
    registry.instances.filterValues { it is FactoryInstanceFactory }.forEach { (index, factory) ->
      registry.saveMapping(allowOverride = true, index, FollowedFactory(factory, ::follow), logWarning = false)
    }
  }

  fun clear() = viewModelStore.clear()

  fun stop() {
    clear()
    work.forEach { it.stopBeforeItsDatabaseCloses() }
    work.clear()
  }

  private fun follow(viewModel: ViewModel) {
    work += viewModel.viewModelScope.coroutineContext.job
  }
}

private class FollowedFactory<T>(
  private val factory: InstanceFactory<T>,
  private val follow: (ViewModel) -> Unit,
) : InstanceFactory<T>(factory.beanDefinition) {
  override fun get(context: ResolutionContext): T = factory.get(context).also { if (it is ViewModel) follow(it) }

  override fun isCreated(context: ResolutionContext?): Boolean = factory.isCreated(context)

  override fun drop(scope: Scope?) = factory.drop(scope)

  override fun dropAll() = factory.dropAll()
}
