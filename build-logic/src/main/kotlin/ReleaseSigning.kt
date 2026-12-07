import org.gradle.api.GradleException
import org.gradle.api.provider.ProviderFactory
import java.io.File

class ReleaseSigning(
  val storeFile: File,
  val storePassword: String,
  val keyAlias: String,
  val keyPassword: String,
) {
  override fun toString(): String = "ReleaseSigning(configured)"

  companion object {
    private const val STORE_FILE = "GLORIANA_SIGNING_STORE_FILE"
    private const val STORE_PASSWORD = "GLORIANA_SIGNING_STORE_PASSWORD"
    private const val KEY_ALIAS = "GLORIANA_SIGNING_KEY_ALIAS"
    private const val KEY_PASSWORD = "GLORIANA_SIGNING_KEY_PASSWORD"

    private val ENV_VARS = listOf(STORE_FILE, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD)

    fun from(env: (String) -> String?, baseDir: File): ReleaseSigning? {
      val present = ENV_VARS.mapNotNull { name ->
        env(name)?.takeIf(String::isNotBlank)?.let { name to it }
      }.toMap()
      if (present.isEmpty()) return null
      val missing = ENV_VARS.filterNot { it in present }
      if (missing.isNotEmpty()) {
        throw GradleException(
          "Incomplete Android release signing configuration; missing or blank: ${missing.joinToString()}",
        )
      }
      return ReleaseSigning(
        storeFile = baseDir.resolve(present.getValue(STORE_FILE)),
        storePassword = present.getValue(STORE_PASSWORD),
        keyAlias = present.getValue(KEY_ALIAS),
        keyPassword = present.getValue(KEY_PASSWORD),
      )
    }

    fun from(providers: ProviderFactory, baseDir: File): ReleaseSigning? =
      from({ name -> providers.environmentVariable(name).orNull }, baseDir)
  }
}
