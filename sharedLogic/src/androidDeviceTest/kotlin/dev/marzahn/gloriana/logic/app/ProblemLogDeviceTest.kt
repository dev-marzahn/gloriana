package dev.marzahn.gloriana.logic.app

import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.IOException
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.uuid.Uuid

class ProblemLogDeviceTest {
  private val marker = "marker-${Uuid.random()}"

  private fun failureQuotingTheMarker() = IOException(marker, IllegalStateException(marker)).apply {
    addSuppressed(IllegalArgumentException(marker))
  }

  private fun appLog(): String = InstrumentationRegistry.getInstrumentation().uiAutomation
    .executeShellCommand("logcat -d --pid=${Process.myPid()}")
    .let { ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } }
    .decodeToString()

  @Test
  fun anEntryWrittenDirectlyNamesEachTypeAndHoldsTheStackButNoMessage() {
    val entryText = "problem-log-probe-${Uuid.random()}"

    platformProblemLog.record(entryText, failureQuotingTheMarker())

    val entry = appLog().substringAfter(entryText, missingDelimiterValue = "")
    assertFalse(marker in entry, entry)
    assertContains(entry, "java.io.IOException")
    assertContains(entry, "Caused by: java.lang.IllegalStateException")
    assertContains(entry, "Suppressed: java.lang.IllegalArgumentException")
    assertContains(entry, "failureQuotingTheMarker")
  }
}
