import org.gradle.api.provider.Provider
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.process.JavaForkOptions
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

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
  extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("jvmMain") {
      dependencies {
        compileOnly(files(extractJcefApiJar.flatMap { it.jcefApiJar }))
      }
    }
  }

  tasks.withType<Test>().matching { it.name != "jvmJcefTest" }.configureEach {
    useJbr()
    systemProperty("java.awt.headless", "true")
    useJUnitPlatform {
      excludeTags(JcefLiveTests.TAG)
    }
  }

  val jcefTestLockFile = File(jbrCacheDir, "jcef-test.lock")
  val jvmJcefTest = tasks.register<Test>("jvmJcefTest") {
    group = "verification"
    description = "Runs live JCEF desktop rendering and hostile-HTML tests in an isolated JVM."
    useJUnitPlatform {
      includeTags(JcefLiveTests.TAG)
    }
    maxParallelForks = 1
    useJbr()
    timeout.set(Duration.ofMinutes(3))
    systemProperty("java.awt.headless", "true")
    systemProperty("junit.jupiter.execution.timeout.default", "60 s")
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    systemProperty("gloriana.jcef.lockFile", jcefTestLockFile.absolutePath)
    testLogging {
      exceptionFormat = TestExceptionFormat.FULL
    }
  }

  extensions.getByType<KotlinMultiplatformExtension>().targets.matching { it.name == "jvm" }.configureEach {
    val testCompilation = compilations.named("test")
    jvmJcefTest.configure {
      testClassesDirs = files(testCompilation.map { it.output.classesDirs })
      classpath = files(
        testCompilation.map { it.output.allOutputs },
        testCompilation.map { it.runtimeDependencyFiles },
      )
    }
  }

  tasks.named("check") {
    dependsOn(jvmJcefTest)
  }

  tasks.named("heavyTest") {
    dependsOn(jvmJcefTest)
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
