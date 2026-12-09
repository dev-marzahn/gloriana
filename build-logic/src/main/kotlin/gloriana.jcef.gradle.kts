import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.time.Duration

val jbrPlatform = JbrPlatform.fromSystem()
val jbrCacheDir = File(gradle.gradleUserHomeDir, "gloriana-jbr")
val jbrVersionSpec = catalog.findVersion("jbr").get().requiredVersion
val jbrSha512 = catalog.findVersion(jbrPlatform.catalogSha512Key).get().requiredVersion
val jbrLayout = JbrProvisioner.layout(jbrCacheDir, jbrVersionSpec, jbrSha512, jbrPlatform)

extensions.add("jbrLayout", jbrLayout)

val provisionJbr = tasks.register<ProvisionJbrTask>("provisionJbr") {
  cacheBaseDir.set(jbrCacheDir)
  versionSpec.set(jbrVersionSpec)
  sha512.set(jbrSha512)
  platformName.set(jbrPlatform.name)
  jcefApiJar.set(layout.buildDirectory.file("jbr/jcef-api.jar"))
}

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
  extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("jvmMain") {
      dependencies {
        compileOnly(files(provisionJbr.flatMap { it.jcefApiJar }))
      }
    }
  }

  val jvmTestTask = tasks.named<Test>("jvmTest")
  jvmTestTask.configure {
    dependsOn(provisionJbr)
    executable(jbrLayout.javaExecutable.absolutePath)
    jvmArgs(JbrProvisioner.JcefJvmArgs)
    systemProperty("java.awt.headless", "true")
    useJUnitPlatform {
      excludeTags("jcef-live")
    }
  }

  val jcefTestLockFile = File(jbrCacheDir, "jcef-test.lock")
  val jvmJcefTest = tasks.register<Test>("jvmJcefTest") {
    group = "verification"
    description = "Runs live JCEF desktop rendering and hostile-HTML tests in an isolated JVM."
    dependsOn(provisionJbr, tasks.named("jvmTestClasses"))
    useJUnitPlatform {
      includeTags("jcef-live")
    }
    testClassesDirs = jvmTestTask.get().testClassesDirs
    classpath = jvmTestTask.get().classpath
    executable(jbrLayout.javaExecutable.absolutePath)
    jvmArgs(JbrProvisioner.JcefJvmArgs)
    timeout.set(Duration.ofMinutes(3))
    systemProperty("java.awt.headless", "true")
    systemProperty("junit.jupiter.execution.timeout.default", "60 s")
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    systemProperty("gloriana.jcef.lockFile", jcefTestLockFile.absolutePath)
  }

  tasks.named("check") {
    dependsOn(jvmJcefTest)
  }
}

pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
  dependencies {
    add("compileOnly", files(provisionJbr.flatMap { it.jcefApiJar }))
  }

  tasks.named<Test>("test").configure {
    dependsOn(provisionJbr)
    executable(jbrLayout.javaExecutable.absolutePath)
    jvmArgs(JbrProvisioner.JcefJvmArgs)
    systemProperty("java.awt.headless", "true")
  }

  tasks.withType<JavaExec>().configureEach {
    dependsOn(provisionJbr)
    executable(jbrLayout.javaExecutable.absolutePath)
    jvmArgs(JbrProvisioner.JcefJvmArgs)
  }
}
