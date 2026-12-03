package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.debug.FaultSwitch
import dev.marzahn.gloriana.logic.presets.PresetWritePoint
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatLibraryCloseTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun closingWaitsForTheShippedPresetBeingWritten() {
    val writing = CountDownLatch(1)
    val goOn = CountDownLatch(1)
    val faults = FaultSwitch().apply {
      onReaching[PresetWritePoint.InsertRowWritten] = {
        writing.countDown()
        goOn.await()
      }
    }
    val library = ChatLibrary(directory, faults = faults)
    assertTrue(writing.await(WAIT_SECONDS, TimeUnit.SECONDS))

    val closing = thread { library.close() }
    closing.join(CLOSE_HEAD_START_MILLIS)
    val closedMidWrite = !closing.isAlive
    goOn.countDown()
    closing.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS))

    assertFalse(closedMidWrite, "The library closed its database while the shipped Preset was being written")
    assertFalse(closing.isAlive)
  }

  private companion object {
    const val WAIT_SECONDS = 10L
    const val CLOSE_HEAD_START_MILLIS = 300L
  }
}
