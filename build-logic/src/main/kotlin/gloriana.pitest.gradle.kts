import info.solidsoft.gradle.pitest.PitestPlugin
import info.solidsoft.gradle.pitest.PitestPluginExtension
import info.solidsoft.gradle.pitest.PitestTask
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
  id("info.solidsoft.pitest")
}

private val pitestCommandLine = catalog.library("pitest-command-line")
private val pitestJunit5Plugin = catalog.library("pitest-junit5-plugin")
private val kotlinStdlib = catalog.library("kotlin-stdlib")
private val coroutineFilterJar = PitestConfig.filterJar()
private fun listFromEnvironment(name: String) =
  providers.environmentVariable(name).map(PitestConfig::parseList).orElse(emptySet())

private val mutationTargets = listFromEnvironment(PitestConfig.TARGETS_ENV)
private val mutationTests = listFromEnvironment(PitestConfig.TESTS_ENV)
private val mutationMatrix = providers.environmentVariable(PitestConfig.MATRIX_ENV)
  .map(PitestConfig::isTruthy)
  .orElse(false)

dependencies {
  add(PitestPlugin.PITEST_CONFIGURATION_NAME, pitestCommandLine)
  add(PitestPlugin.PITEST_CONFIGURATION_NAME, pitestJunit5Plugin)
  add(PitestPlugin.PITEST_CONFIGURATION_NAME, kotlinStdlib)
}

private fun configurePitest(taskProvider: TaskProvider<PitestTask>, testTaskName: String) {
  val targets = mutationTargets
  val tests = mutationTests
  val matrix = mutationMatrix
  taskProvider.configure {
    targetClasses.set(targets)
    targetTests.set(tests.map(PitestConfig::testsToRun))
    fullMutationMatrix.set(matrix)
    outputFormats.set(setOf("XML"))
    timestampedReports.set(false)
    failWhenNoMutations.set(false)
    avoidCallsTo.set(PitestConfig.avoidCallsTo)
    excludedMethods.set(PitestConfig.excludedMethods)
    excludedClasses.set(PitestConfig.excludedClasses)
    threads.set(buildSlotCpus().map(BuildSlot::halfTheSlot))
    excludedGroups.set(PitestConfig.excludedGroups)
    launchClasspath.from(coroutineFilterJar)
    mainProcessJvmArgs.set(listOf("-Xmx${PitestConfig.MAX_HEAP_SIZE}"))
    childProcessJvmArgs.set(listOf("-Xmx${PitestConfig.MAX_HEAP_SIZE}", "-Djava.awt.headless=true"))
    childProcessJvmArgs.addAll(
      provider {
        tasks.named<Test>(testTaskName).get().systemProperties
          .filterKeys { it != "java.awt.headless" }
          .filterValues { it != null }
          .map { (key, value) -> "-D$key=$value" }
      },
    )
    pluginManager.withPlugin("gloriana.jcef") {
      val jbr = project.extensions.getByType(typeOf<Provider<JbrLayout>>())
      jvmPath.set(layout.file(jbr.map { it.javaExecutable }))
      childProcessJvmArgs.addAll(JbrProvisioner.JcefJvmArgs)
    }
    onlyIf { targets.get().isNotEmpty() }
    outputs.upToDateWhen { false }
  }
}

pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
  extensions.configure<PitestPluginExtension> {
    pitestVersion.set(pitestCommandLine.map { requireNotNull(it.version) })
    junit5PluginVersion.set(pitestJunit5Plugin.map { requireNotNull(it.version) })
    useClasspathFile.set(true)
  }
  configurePitest(tasks.named<PitestTask>(PitestPlugin.PITEST_TASK_NAME), "test")
}

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
  val pitestTask = tasks.register<PitestTask>(PitestPlugin.PITEST_TASK_NAME) {
    group = PitestPlugin.PITEST_TASK_GROUP
    description = "Run PIT analysis for JVM target classes"
    dependsOn("jvmTestClasses")
    rootDir = projectDir
    launchClasspath.from(configurations.named(PitestPlugin.PITEST_CONFIGURATION_NAME))
    reportDir.set(layout.buildDirectory.dir("reports/${PitestPlugin.PITEST_REPORT_DIRECTORY_NAME}"))
    defaultFileForHistoryData.set(layout.buildDirectory.file("pitHistory.txt"))
    useAdditionalClasspathFile.set(true)
    additionalClasspathFile.set(layout.buildDirectory.file("pitestClasspath"))
  }

  extensions.getByType<KotlinMultiplatformExtension>().targets.matching { it.name == "jvm" }.configureEach {
    val mainCompilation = compilations.named("main")
    val testCompilation = compilations.named("test")
    pitestTask.configure {
      mutableCodePaths.from(mainCompilation.map { it.output.classesDirs })
      sourceDirs.from(mainCompilation.map { it.allKotlinSourceSets.flatMap { set -> set.kotlin.srcDirs } })
      additionalClasspath.from(
        testCompilation.map { it.output.allOutputs },
        mainCompilation.map { it.output.allOutputs },
        testCompilation.map { it.runtimeDependencyFiles },
      )
    }
  }

  configurePitest(pitestTask, "jvmTest")
}
