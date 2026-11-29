package dev.marzahn.gloriana.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalNetworkPermissionTest {
  @BeforeTest
  fun mainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun resetMainDispatcher() = Dispatchers.resetMain()

  @Test
  fun withNoScreenToAskOnItIsDenied() = runTest {
    assertFalse(LocalNetworkPermission { false }.request())
  }

  @Test
  fun alreadyGrantedIsAllowedWithoutAsking() = runTest {
    val permission = LocalNetworkPermission { true }
    var shown = 0
    permission.promptWith { shown++ }

    assertTrue(permission.request())
    assertEquals(0, shown)
  }

  @Test
  fun theAnswerOnScreenIsTheResult() = runTest {
    var granted = false
    val permission = LocalNetworkPermission { granted }
    var shown = 0
    permission.promptWith { shown++ }

    val first = async { permission.request() }
    val second = async { permission.request() }
    runCurrent()
    granted = true
    permission.answered(true)

    assertEquals(listOf(true, true), listOf(first.await(), second.await()))
    assertEquals(1, shown)
  }

  @Test
  fun everyCallerWaitingOnTheDialogGetsItsDenialAndItIsShownOnce() = runTest {
    val permission = LocalNetworkPermission { false }
    var shown = 0
    permission.promptWith { shown++ }

    val first = async { permission.request() }
    val second = async { permission.request() }
    runCurrent()
    permission.answered(false)

    assertEquals(listOf(false, false), listOf(first.await(), second.await()))
    assertEquals(1, shown)
  }

  @Test
  fun aScreenClosedForGoodWhileAskingIsADenial() = runTest {
    val permission = LocalNetworkPermission { false }
    permission.promptWith {}

    val asked = async { permission.request() }
    runCurrent()
    permission.noPrompt()
    permission.answered(false)

    assertFalse(asked.await())
    assertFalse(permission.request())
  }
}
