import dev.marzahn.conventions.gradle.TestTiersExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.process.JavaForkOptions
import org.jetbrains.compose.desktop.application.tasks.AbstractCreateDistributableTask
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.time.Duration

val jbrPlatform = JbrPlatform.fromSystem()
val jbrCacheDir = File(gradle.gradleUserHomeDir, "gloriana-jbr")

val jbrLayout = providers.of(EnsureJbrInstalled::class) {
  parameters.cacheBaseDir.set(jbrCacheDir)
  parameters.versionSpec.set(catalog.findVersion("jbr").get().requiredVersion)
  parameters.sha512.set(catalog.findVersion(jbrPlatform.catalogSha512Key).get().requiredVersion)
  parameters.platformName.set(jbrPlatform.name)
}

extensions.add(typeOf<Provider<JbrLayout>>(), "jbrLayout", jbrLayout)

fun JavaForkOptions.useJbr() {
  executable(jbrLayout.get().javaExecutable.absolutePath)
  jvmArgs(JbrProvisioner.JcefJvmArgs)
}

val extractJcefApiJar = tasks.register<ExtractJcefApiJarTask>("extractJcefApiJar") {
  jcefJmod.set(layout.file(jbrLayout.map { it.jcefJmod }))
  jcefApiJar.set(layout.buildDirectory.file("jbr/jcef-api.jar"))
}

tasks.withType<AbstractCreateDistributableTask>().configureEach {
  doLast(CheckAppsHaveJcefAction(destinationDir, jbrPlatform))
}

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
  extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("jvmMain") {
      dependencies {
        compileOnly(files(extractJcefApiJar.flatMap { it.jcefApiJar }))
      }
    }
  }

  tasks.withType<Test>().configureEach {
    useJbr()
    systemProperty("java.awt.headless", "true")
  }

  extensions.configure<TestTiersExtension> {
    ownTags.addAll(IsolatedTests.entries.map { it.tag })
  }

  fun registerIsolated(tests: IsolatedTests, description: String, configure: Test.() -> Unit): TaskProvider<Test> =
    tasks.register<Test>(tests.taskName) {
      group = "verification"
      this.description = description
      val fastTest = tasks.named<Test>("fastTest").get()
      testClassesDirs = fastTest.testClassesDirs
      classpath = fastTest.classpath
      useJUnitPlatform {
        includeTags(tests.tag)
      }
      maxParallelForks = 1
      timeout.set(Duration.ofMinutes(3))
      systemProperty("junit.jupiter.execution.timeout.default", "60 s")
      testLogging {
        exceptionFormat = TestExceptionFormat.FULL
      }
      configure()
    }

  val jcefTestLockFile = File(jbrCacheDir, "jcef-test.lock")
  val jcefLiveTest = registerIsolated(
    IsolatedTests.JcefLive,
    "Runs live JCEF desktop rendering and hostile-HTML tests in an isolated JVM.",
  ) {
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    systemProperty("gloriana.jcef.lockFile", jcefTestLockFile.absolutePath)
  }

  val windowTest = registerIsolated(
    IsolatedTests.DesktopWindow,
    "Runs the tests that open a real desktop window. Needs a display and fails without one.",
  ) {
    systemProperty("java.awt.headless", "false")
  }

  tasks.named("heavyTest") {
    finalizedBy(jcefLiveTest, windowTest)
  }
}

pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
  dependencies {
    add("compileOnly", files(extractJcefApiJar.flatMap { it.jcefApiJar }))
  }

  tasks.withType<Test>().configureEach {
    useJbr()
    systemProperty("java.awt.headless", "true")
  }

  tasks.withType<JavaExec>().configureEach {
    useJbr()
  }
}
