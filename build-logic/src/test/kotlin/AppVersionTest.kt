import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppVersionTest {
  @Test
  fun parsesMajorMinorPatch() {
    assertEquals(AppVersion(1, 2, 3), AppVersion.parse("1.2.3"))
  }

  @Test
  fun prereleaseLabelChangesOnlyTheAndroidVersionName() {
    val stable = AppVersion.parse("100.2.0")
    val prerelease = AppVersion.parse("100.2.0", "100.2.0+12.fa9720c")
    assertEquals("100.2.0", stable.versionName)
    assertEquals("100.2.0+12.fa9720c", prerelease.versionName)
    assertEquals("100.2.0", prerelease.toString())
    assertEquals(stable.code, prerelease.code)
    Abi.entries.forEach { assertEquals(stable.codeFor(it), prerelease.codeFor(it)) }
  }

  @Test
  fun rejectsAnythingButThreeNumbers() {
    listOf("1.2", "1.2.3-beta", "a.b.c", "").forEach { text ->
      assertFailsWith<IllegalArgumentException>(text) { AppVersion.parse(text) }
    }
  }

  @Test
  fun rejectsPartsThatOverflowTheirSlots() {
    assertFailsWith<IllegalArgumentException> { AppVersion(1, 100, 0) }
    assertFailsWith<IllegalArgumentException> { AppVersion(1, 0, 100) }
  }

  @Test
  fun rejectsAMajorWhoseCodesPassPlaysLimit() {
    val highest = AppVersion(20999, 99, 99)
    assertTrue(Abi.entries.all { highest.codeFor(it) <= AppVersion.MAX_VERSION_CODE })
    assertFailsWith<IllegalArgumentException> { AppVersion(21000, 0, 0) }
    assertFailsWith<IllegalArgumentException> { AppVersion(Int.MAX_VALUE, 0, 0) }
  }

  @Test
  fun codeKeepsEveryPartInItsOwnDigits() {
    assertEquals(10203, AppVersion(1, 2, 3).code)
    assertEquals(9999, AppVersion(0, 99, 99).code)
  }

  @Test
  fun abiCodeAppendsTheAbiSlot() {
    val firstRelease = AppVersion.parse("100.1.0")
    assertEquals(10001001, firstRelease.codeFor(Abi.ArmeabiV7a))
    assertEquals(10001002, firstRelease.codeFor(Abi.Arm64V8a))
    assertEquals(10001003, firstRelease.codeFor(Abi.X8664))
  }

  @Test
  fun everyAbiOfANewerVersionOutranksEveryAbiOfAnOlderOne() {
    assertOutranks(newer = AppVersion(100, 1, 1), older = AppVersion(100, 1, 0))
  }

  @Test
  fun aNewEpochOutranksTheLastVersionOfTheOldOne() {
    assertOutranks(newer = AppVersion(101, 0, 0), older = AppVersion(100, 99, 99))
  }

  private fun assertOutranks(newer: AppVersion, older: AppVersion) {
    val highestOlderCode = Abi.entries.maxOf { older.codeFor(it) }
    val lowestNewerCode = Abi.entries.minOf { newer.codeFor(it) }
    assertTrue(lowestNewerCode > highestOlderCode, "$newer's codes must all exceed $older's")
  }

  @Test
  fun findsAnAbiById() {
    assertEquals(Abi.X8664, Abi.of("x86_64"))
  }

  @Test
  fun namesTheKnownAbisForAnUnknownOne() {
    val error = assertFailsWith<IllegalArgumentException> { Abi.of("mips") }
    assertTrue("arm64-v8a" in error.message.orEmpty())
  }
}
