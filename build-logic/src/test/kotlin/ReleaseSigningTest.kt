import org.gradle.api.GradleException
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseSigningTest {
  private val baseDir = File("/workspace/gloriana")

  private val complete = mapOf(
    "GLORIANA_SIGNING_STORE_FILE" to "/secret/path/release.keystore",
    "GLORIANA_SIGNING_STORE_PASSWORD" to "super-secret-store-pass",
    "GLORIANA_SIGNING_KEY_ALIAS" to "secret-alias",
    "GLORIANA_SIGNING_KEY_PASSWORD" to "super-secret-key-pass",
  )

  @Test
  fun returnsNullWhenNoEnvVarsAreSet() {
    assertNull(ReleaseSigning.from({ null }, baseDir))
  }

  @Test
  fun returnsNullWhenAllEnvVarsAreEmpty() {
    assertNull(ReleaseSigning.from({ "" }, baseDir))
  }

  @Test
  fun returnsNullWhenAllEnvVarsAreBlank() {
    assertNull(ReleaseSigning.from({ "   " }, baseDir))
  }

  @Test
  fun returnsSigningConfigWhenAllEnvVarsAreSet() {
    val signing = assertNotNull(ReleaseSigning.from(complete::get, baseDir))

    assertEquals(File("/secret/path/release.keystore"), signing.storeFile)
    assertEquals("super-secret-store-pass", signing.storePassword)
    assertEquals("secret-alias", signing.keyAlias)
    assertEquals("super-secret-key-pass", signing.keyPassword)
  }

  @Test
  fun resolvesRelativeStoreFileAgainstBaseDir() {
    val relative = complete + ("GLORIANA_SIGNING_STORE_FILE" to "keys/release.jks")
    val signing = assertNotNull(ReleaseSigning.from(relative::get, baseDir))

    assertEquals(File("/workspace/gloriana/keys/release.jks"), signing.storeFile)
  }

  @Test
  fun failsNamingEachMissingEmptyOrBlankVariableWithoutLeakingValues() {
    val partial = mapOf(
      "GLORIANA_SIGNING_STORE_FILE" to "/secret/path/release.keystore",
      "GLORIANA_SIGNING_KEY_ALIAS" to "",
      "GLORIANA_SIGNING_STORE_PASSWORD" to "   ",
    )

    val error = assertFailsWith<GradleException> { ReleaseSigning.from(partial::get, baseDir) }
    val message = error.message.orEmpty()

    assertTrue("missing or blank" in message, message)
    assertTrue("GLORIANA_SIGNING_STORE_PASSWORD" in message, message)
    assertTrue("GLORIANA_SIGNING_KEY_ALIAS" in message, message)
    assertTrue("GLORIANA_SIGNING_KEY_PASSWORD" in message, message)
    assertFalse("GLORIANA_SIGNING_STORE_FILE" in message, message)
    assertFalse("/secret/path/release.keystore" in message, message)
  }

  @Test
  fun toStringDoesNotRevealSecretsOrPath() {
    val signing = assertNotNull(ReleaseSigning.from(complete::get, baseDir))
    val text = signing.toString()

    complete.values.forEach { secret ->
      assertFalse(secret in text, "toString leaked a signing value: $text")
    }
  }

  @Test
  fun readsEnvironmentVariablesFromProviderFactory() {
    val signing = assertNotNull(ReleaseSigning.from(fakeProviders(complete), baseDir))

    assertEquals(File("/secret/path/release.keystore"), signing.storeFile)
    assertEquals("super-secret-store-pass", signing.storePassword)
    assertEquals("secret-alias", signing.keyAlias)
    assertEquals("super-secret-key-pass", signing.keyPassword)
  }

  private fun fakeProviders(env: Map<String, String>): ProviderFactory =
    Proxy.newProxyInstance(
      ProviderFactory::class.java.classLoader,
      arrayOf(ProviderFactory::class.java),
    ) { _, method, args ->
      when (method.name) {
        "environmentVariable" -> fakeProvider(env[args[0] as String])
        else -> error("Unexpected ProviderFactory call: ${method.name}")
      }
    } as ProviderFactory

  private fun fakeProvider(value: String?): Any =
    Proxy.newProxyInstance(
      Provider::class.java.classLoader,
      arrayOf(Provider::class.java),
    ) { _, method, _ ->
      when (method.name) {
        "getOrNull" -> value
        else -> error("Unexpected Provider call: ${method.name}")
      }
    }
}
