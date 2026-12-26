import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class OfflineManifestTest {
  @TempDir
  lateinit var directory: File

  @Test
  fun findsEveryPermissionThatOpensANetworkHoweverItIsAskedFor() {
    val manifest = manifest(
      """<uses-permission android:name="android.permission.INTERNET"/>""",
      """<uses-permission android:name="android.permission.WAKE_LOCK"/>""",
      """<uses-permission-sdk-23 android:name="android.permission.ACCESS_LOCAL_NETWORK"/>""",
    )

    assertEquals(
      listOf("android.permission.INTERNET", "android.permission.ACCESS_LOCAL_NETWORK"),
      networkPermissionsIn(manifest),
    )
  }

  private fun manifest(vararg permissions: String): File = File(directory, "AndroidManifest.xml").apply {
    writeText(
      """<manifest xmlns:android="http://schemas.android.com/apk/res/android">${permissions.joinToString("")}</manifest>""",
    )
  }
}
