package dev.marzahn.gloriana.logic.tavo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TavoBackupInfoTest {
  @Test
  fun parsesSupportedBackupInfo() {
    val text = """
      timestamp: 2026-12-08T13:37:02.033314Z
      app_version: 1.15.0
      database_format: 2
      minimum_restore_version: 1.15.0
      plugins_included: true
      description: Tavo App data backup
      themes_included: true
    """.trimIndent()

    val info = parseTavoBackupInfo(text)

    assertEquals(
      TavoBackupInfo(
        appVersion = "1.15.0",
        databaseFormat = 2,
        minimumRestoreVersion = TavoVersion(listOf(1, 15, 0)),
      ),
      info,
    )
    assertFalse(checkNotNull(info).isNewerThanSupported)
  }

  @Test
  fun comparesVersionsByNumericSegments() {
    assertTrue(checkNotNull(TavoVersion.parse("1.14.9")) < checkNotNull(TavoVersion.parse("1.15.0")))
    assertEquals(0, checkNotNull(TavoVersion.parse("1.15")).compareTo(checkNotNull(TavoVersion.parse("1.15.0"))))
    assertTrue(checkNotNull(TavoVersion.parse("1.15.1")) > checkNotNull(TavoVersion.parse("1.15.0")))
    assertTrue(checkNotNull(TavoVersion.parse("1.16.0")) > checkNotNull(TavoVersion.parse("1.15.0")))
    assertTrue(checkNotNull(TavoVersion.parse("2.0.0")) > checkNotNull(TavoVersion.parse("1.15.0")))
  }

  @Test
  fun flagsNewerDatabaseFormatOrRestoreVersion() {
    val newerDb = parseTavoBackupInfo("database_format: 3\nminimum_restore_version: 1.15.0")
    val newerApp = parseTavoBackupInfo("database_format: 2\nminimum_restore_version: 1.15.1")
    val older = parseTavoBackupInfo("database_format: 1\nminimum_restore_version: 1.14.0")

    assertTrue(checkNotNull(newerDb).isNewerThanSupported)
    assertTrue(checkNotNull(newerApp).isNewerThanSupported)
    assertFalse(checkNotNull(older).isNewerThanSupported)
  }

  @Test
  fun rejectsMissingOrMalformedFields() {
    assertNull(parseTavoBackupInfo("minimum_restore_version: 1.15.0"))
    assertNull(parseTavoBackupInfo("database_format: 0\nminimum_restore_version: 1.15.0"))
    assertNull(parseTavoBackupInfo("database_format: 2"))
    assertNull(parseTavoBackupInfo("database_format: 2\nminimum_restore_version: 1.15.beta"))
    assertNull(parseTavoBackupInfo("not a key value line"))
  }
}
