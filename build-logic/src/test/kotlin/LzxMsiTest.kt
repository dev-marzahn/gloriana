import org.gradle.api.plugins.ExtensionAware
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.compose.desktop.DesktopExtension
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LzxMsiTest {
  @Test
  fun theInstallerPacksTheReleaseAppThatComposeCreates(@TempDir tempDir: File) {
    val project = ProjectBuilder.builder().withProjectDir(tempDir).build()
    project.pluginManager.apply("org.jetbrains.kotlin.jvm")
    project.pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
    project.pluginManager.apply("org.jetbrains.compose")
    val desktop = (project.extensions.getByName("compose") as ExtensionAware).extensions.getByType(DesktopExtension::class.java)
    desktop.application {
      mainClass = "MainKt"
      nativeDistributions {
        targetFormats(TargetFormat.Msi)
        packageName = "Gloriana"
        packageVersion = "1.0.0"
      }
    }
    val jbr = JbrProvisioner.layout(tempDir, "1.0-b1", "a".repeat(128), JbrPlatform.WindowsX64)
    project.afterEvaluate { registerPackageReleaseLzxMsi(jbr) }

    val lzxMsi = project.getTasksByName("packageReleaseLzxMsi", false).single() as PackageLzxMsiTask

    assertEquals(
      project.layout.buildDirectory.dir("compose/binaries/main-release/app/Gloriana").get().asFile,
      lzxMsi.appImage.get().asFile,
    )
  }

  @Test
  fun onlyTheCabinetsCompressionChangesInTheInstallerTemplate() {
    assertEquals(
      """
      <Product UpgradeCode="$(var.JpProductUpgradeCode)">
        <Media CompressionLevel="high" Id="1" Cabinet="Data.cab" EmbedCab="yes" />
        <Upgrade Id="$(var.JpProductUpgradeCode)"/>
      </Product>
      """,
      withLzxCabinet(
        """
      <Product UpgradeCode="$(var.JpProductUpgradeCode)">
        <Media Id="1" Cabinet="Data.cab" EmbedCab="yes" />
        <Upgrade Id="$(var.JpProductUpgradeCode)"/>
      </Product>
      """,
      ),
    )
  }

  @Test
  fun aTemplateWhoseCabinetTheJdkChangedIsRefused() {
    val changedTemplates = listOf(
      """<Product><MediaTemplate EmbedCab="yes" /></Product>""",
      """<Product><Media Id="1" Cabinet="a.cab" /><Media Id="2" Cabinet="b.cab" /></Product>""",
      """<Product><Media Id="1" Cabinet="Data.cab" CompressionLevel="mszip" /></Product>""",
    )

    changedTemplates.forEach { template ->
      assertFailsWith<IllegalStateException>(template) { withLzxCabinet(template) }
    }
  }

  @Test
  fun noneOrSeveralInstallersFailNamingTheFolderAndItsFiles(@TempDir tempDir: File) {
    val none = assertFailsWith<IllegalStateException> { onlyMsiIn(tempDir) }
    assertEquals("Expected jpackage to leave exactly one .msi in $tempDir, found: no files", none.message)

    val installer = File(tempDir, "Gloriana-1.0.0.msi").apply { createNewFile() }
    assertEquals(installer, onlyMsiIn(tempDir))

    File(tempDir, "Gloriana-1.0.1.msi").createNewFile()
    val several = assertFailsWith<IllegalStateException> { onlyMsiIn(tempDir) }
    assertEquals(
      "Expected jpackage to leave exactly one .msi in $tempDir, found: Gloriana-1.0.0.msi, Gloriana-1.0.1.msi",
      several.message,
    )
  }
}
