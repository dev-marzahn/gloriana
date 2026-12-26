package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.api.ConnectionProbe
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ProbeResult
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val WAIT_MILLIS = 10_000L
private const val SAVED_MODEL = "model-1"
private const val OTHER_MODEL = "model-2"
private const val SAVED_MODEL_CONTEXT = 128_000
private const val OTHER_MODEL_CONTEXT = 32_000

private class ListingProbe(private val models: List<HostModel>) : ConnectionProbe {
  override suspend fun test(draft: ConnectionDraft, stored: Connection?): ProbeResult<String> =
    ProbeResult.Failed(ModelApiError.Unreachable)

  override suspend fun models(draft: ConnectionDraft, stored: Connection?) = ProbeResult.Done(models)
}

private class FailingOnceProbe(private val models: List<HostModel>) : ConnectionProbe {
  private var asked = 0

  override suspend fun test(draft: ConnectionDraft, stored: Connection?): ProbeResult<String> =
    ProbeResult.Failed(ModelApiError.Unreachable)

  override suspend fun models(draft: ConnectionDraft, stored: Connection?): ProbeResult<List<HostModel>> =
    if (asked++ == 0) ProbeResult.Failed(ModelApiError.Unreachable) else ProbeResult.Done(models)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ModelPickTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private val listed = listOf(
    HostModel(SAVED_MODEL, "Model One", SAVED_MODEL_CONTEXT),
    HostModel(OTHER_MODEL, null, OTHER_MODEL_CONTEXT),
  )

  private suspend fun CoroutineScope.pageListing(
    library: LiveLibrary,
    probe: ConnectionProbe = ListingProbe(listed),
  ): ConnectionViewModel {
    val saved = library.created("Work")
    library.koin.loadModules(listOf(module { single<ConnectionProbe> { probe } }), allowOverride = true)
    val page = library.viewModel<ConnectionViewModel>()
    launch(Dispatchers.Main) { page.state.collect {} }
    page.show(ConnectionRoute.Saved(saved.id))
    page.shown { true }
    return page
  }

  private suspend fun ConnectionViewModel.shown(matches: (ConnectionPageState.Shown) -> Boolean) =
    withTimeout(WAIT_MILLIS) { state.first { it is ConnectionPageState.Shown && matches(it) } }
      .let { assertIs<ConnectionPageState.Shown>(it) }

  @Test
  fun fetchingTheListTakesTheContextSizeOfTheChosenModel() = LiveLibrary.use { library ->
    runBlocking {
      val page = pageListing(library)

      page.on(PageIntent.OpenModelList)

      val shown = page.shown { (it.activity as? PageActivity.PickingModel)?.list is ModelList.Listed }
      assertEquals(listed, assertIs<ModelList.Listed>(assertIs<PageActivity.PickingModel>(shown.activity).list).models)
      assertEquals(SAVED_MODEL_CONTEXT, shown.form.hostContextTokens)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun retryAfterAFailedListAsksTheHostAgain() = LiveLibrary.use { library ->
    runBlocking {
      val page = pageListing(library, FailingOnceProbe(listed))
      page.on(PageIntent.OpenModelList)
      page.shown { (it.activity as? PageActivity.PickingModel)?.list is ModelList.Failed }

      page.on(PageIntent.RetryModelList)

      page.shown { (it.activity as? PageActivity.PickingModel)?.list is ModelList.Listed }
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aPickedModelsContextSizeIsSavedWithTheConnection() = LiveLibrary.use { library ->
    runBlocking {
      val page = pageListing(library)
      page.on(PageIntent.OpenModelList)
      page.shown { (it.activity as? PageActivity.PickingModel)?.list is ModelList.Listed }

      page.on(PageIntent.PickModel(listed.last()))
      page.shown { it.activity == PageActivity.Idle && it.form.model == OTHER_MODEL }
      page.on(PageIntent.Save)

      page.shown { it.saved?.fields?.model == OTHER_MODEL }
      assertEquals(OTHER_MODEL_CONTEXT, library.connections().single().fields.hostContextTokens)
      coroutineContext.cancelChildren()
    }
  }
}
