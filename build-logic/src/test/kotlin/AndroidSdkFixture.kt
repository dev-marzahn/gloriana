import java.io.File
import java.util.Properties

fun useLocalAndroidSdkIn(projectDir: File) {
  val localProperties = System.getProperty("test.local.properties")?.let(::File)?.takeIf(::namesAnSdk)
  if (localProperties != null) {
    localProperties.copyTo(File(projectDir, "local.properties"), overwrite = true)
    return
  }
  val environmentSdk = listOf("ANDROID_HOME", "ANDROID_SDK_ROOT")
    .firstNotNullOfOrNull { System.getenv(it)?.takeIf(String::isNotBlank) }
  require(environmentSdk != null && File(environmentSdk).isDirectory) {
    "This test needs an Android SDK, from local.properties (sdk.dir) or ANDROID_HOME / ANDROID_SDK_ROOT"
  }
}

private fun namesAnSdk(localProperties: File): Boolean = localProperties.isFile &&
  !Properties().apply { localProperties.inputStream().use(::load) }.getProperty("sdk.dir").isNullOrBlank()
