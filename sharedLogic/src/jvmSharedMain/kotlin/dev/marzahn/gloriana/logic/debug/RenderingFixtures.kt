package dev.marzahn.gloriana.logic.debug

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private const val FIXTURE_ROOT = "/renderingFixtures"

@Serializable
enum class RenderingFixtureTier {
  @SerialName("native")
  Native,

  @SerialName("web")
  Web,
}

@Serializable
enum class RenderingFixtureScope {
  @SerialName("character")
  Character,

  @SerialName("summarisation")
  Summarisation,
}

@Serializable
data class RenderingFixtureRegexScript(
  val scope: RenderingFixtureScope,
  val valid: Boolean,
  val script: JsonObject,
)

@Serializable
data class RenderingFixture(
  val name: String,
  val expectedTier: RenderingFixtureTier,
  val marker: String? = null,
  val card: JsonObject,
  val regexScripts: List<RenderingFixtureRegexScript> = emptyList(),
) {
  fun cardBytes(): ByteArray = card.toString().encodeToByteArray()
}

@Serializable
data class CapturedRegexOutput(
  val scriptName: String,
  val scope: RenderingFixtureScope,
  val valid: Boolean,
  val input: String,
  val output: String,
)

@Serializable
data class RenderingFixtureGolden(
  val sillyTavernVersion: String,
  val promptTemplateVersion: String? = null,
  val fixture: String,
  val expectedTier: RenderingFixtureTier,
  val greetingHtml: String,
  val greetingText: String,
  val ejsError: String? = null,
  val regexOutputs: List<CapturedRegexOutput> = emptyList(),
  val pageErrors: List<String> = emptyList(),
)

object RenderingFixtures {
  val names: List<String> by lazy {
    Json.decodeFromString(readResource("$FIXTURE_ROOT/manifest.json"))
  }

  fun all(): List<RenderingFixture> = names.map(::byName)

  fun byName(name: String): RenderingFixture =
    Json.decodeFromString(readResource("$FIXTURE_ROOT/$name/fixture.json"))

  fun golden(name: String): RenderingFixtureGolden =
    Json.decodeFromString(readResource("$FIXTURE_ROOT/$name/golden.json"))

  fun cardBytes(name: String): ByteArray = byName(name).cardBytes()

  private fun readResource(path: String): String = checkNotNull(
    RenderingFixtures::class.java.getResourceAsStream(path),
  ) { "Missing rendering fixture resource: $path" }.bufferedReader().use { it.readText() }
}
