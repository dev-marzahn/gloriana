import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ElizabethScriptTest {
  @TempDir
  lateinit var tempDir: File

  private val script = File(requireNotNull(System.getProperty("test.elizabeth.script")))
  private val project by lazy { File(tempDir, "project").apply { mkdirs() } }
  private val upstream by lazy { File(tempDir, "upstream").apply { mkdirs() } }

  private val tokensPath = "sharedUI/src/commonMain/kotlin/dev/marzahn/gloriana/ui/theme/ElizabethTokens.kt"
  private val resources = "sharedUI/src/commonMain/composeResources"
  private val colorsPath = "androidApp/src/main/res/values/colors.xml"
  private val fontNames = listOf(
    "inter/compose/inter_regular.ttf", "inter/compose/inter_medium.ttf", "inter/compose/inter_semibold.ttf",
    "literata/compose/literata_regular.ttf", "literata/compose/literata_italic.ttf",
    "literata/compose/literata_bold.ttf", "literata/compose/literata_bold_italic.ttf",
    "jetbrains-mono/compose/jetbrains_mono_regular.ttf",
  )
  private val licences = mapOf(
    "fonts/inter/OFL.txt" to "Inter-LICENSE.txt",
    "fonts/literata/OFL.txt" to "Literata-OFL.txt",
    "fonts/jetbrains-mono/OFL.txt" to "JetBrainsMono-OFL.txt",
  )
  private val oldPin = "0".repeat(40)

  private fun tokens(light: String, dark: String) =
    """
    val ElizabethLight: ElizabethScheme = ElizabethScheme(
      bg = Color(0xFF$light),
    )
    val ElizabethDark: ElizabethScheme = ElizabethScheme(
      bg = Color(0xFF$dark),
    )
    """.trimIndent() + "\n"

  private fun colorsXml(light: String, dark: String) =
    """
    <resources>
        <color name="canvas_light">#$light</color>
        <color name="canvas_dark">#$dark</color>
    </resources>
    """.trimIndent() + "\n"

  private fun write(root: File, path: String, text: String) =
    File(root, path).apply { parentFile.mkdirs() }.writeText(text)

  private fun givenProject() {
    write(project, "build-logic/elizabeth.version", "$oldPin\n")
    write(project, tokensPath, "old tokens\n")
    fontNames.forEach { write(project, "$resources/font/${it.substringAfterLast('/')}", "old font\n") }
    licences.values.forEach { write(project, "$resources/files/licenses/$it", "old licence\n") }
    write(project, colorsPath, colorsXml("111111", "222222"))
  }

  private fun givenUpstream(missing: String? = null): String {
    write(upstream, "dist/ElizabethTokens.kt", tokens("FAF8F7", "121111"))
    fontNames.map { "fonts/$it" }.filter { it != missing }.forEach { write(upstream, it, "new font $it\n") }
    licences.keys.forEach { write(upstream, it, "new licence $it\n") }
    git(upstream, "init", "-q")
    git(upstream, "add", ".")
    git(upstream, "-c", "user.name=fixture", "-c", "user.email=fixture@example.invalid", "commit", "-q", "-m", "fixture")
    return git(upstream, "rev-parse", "HEAD").trim()
  }

  private fun git(dir: File, vararg args: String): String {
    val process = ProcessBuilder(listOf("git", *args)).directory(dir).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()
    assertEquals(0, process.waitFor(), output)
    return output
  }

  private fun runScript(vararg args: String): Int {
    val process = ProcessBuilder(listOf("bash", script.absolutePath, *args))
      .directory(project)
      .redirectErrorStream(true)
      .apply { environment()["ELIZABETH_SOURCE"] = upstream.absolutePath }
      .start()
    process.inputStream.bufferedReader().readText()
    return process.waitFor()
  }

  private fun projectFiles(): Map<String, String> =
    project.walkTopDown().filter { it.isFile }.associate { it.relativeTo(project).path to it.readText() }

  @Test
  fun anUpdateFromAnIncompleteUpstreamChangesNothing() {
    givenProject()
    val version = givenUpstream(missing = "fonts/jetbrains-mono/compose/jetbrains_mono_regular.ttf")
    val before = projectFiles()

    assertNotEquals(0, runScript(version))
    assertEquals(before, projectFiles())
  }

  @Test
  fun anUpdateInstallsEveryFileSyncsTheLaunchCanvasesAndPinsThenTheCheckPasses() {
    givenProject()
    val version = givenUpstream()

    assertEquals(0, runScript(version))
    assertEquals("$version\n", File(project, "build-logic/elizabeth.version").readText())
    assertEquals(tokens("FAF8F7", "121111"), File(project, tokensPath).readText())
    assertEquals(colorsXml("FAF8F7", "121111"), File(project, colorsPath).readText())
    assertTrue(File(project, "$resources/font/jetbrains_mono_regular.ttf").readText().startsWith("new font"))
    assertEquals(0, runScript())
  }

  @Test
  fun theCheckFailsOnAHandEditedLaunchCanvas() {
    givenProject()
    assertEquals(0, runScript(givenUpstream()))
    write(project, colorsPath, colorsXml("FAF8F7", "000000"))

    assertNotEquals(0, runScript())
  }

  @Test
  fun aReleaseTagPinsChecksAndFailsWhenTokensDrift() {
    givenProject()
    givenUpstream()
    git(upstream, "tag", "v100.0.0")

    assertEquals(0, runScript("v100.0.0"))
    assertEquals("v100.0.0\n", File(project, "build-logic/elizabeth.version").readText())
    assertEquals(0, runScript())

    write(project, tokensPath, tokens("FAF8F7", "000000"))
    assertNotEquals(0, runScript())
  }
}
