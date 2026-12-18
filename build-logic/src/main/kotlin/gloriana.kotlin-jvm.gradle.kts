plugins {
  id("org.jetbrains.kotlin.jvm")
}

compileJavaAgainstJvmLevel()

kotlin {
  compilerOptions {
    compileAgainstJvmLevel()
    failOnWarnings()
  }
}

runTestsOnJUnitPlatform(configurations.testImplementation, configurations.testRuntimeOnly)

private val testSourceSet = sourceSets.named("test")
registerTieredTests(
  sourceClassesDirs = testSourceSet.map { it.output.classesDirs },
  sourceClasspath = testSourceSet.map { it.runtimeClasspath },
  extraFastCheckDeps = listOf(tasks.named("classes")),
)
