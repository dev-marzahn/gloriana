import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions

private val testMaxHeapSize = catalog.version("test-max-heap")
private val testForks = buildSlotCpus().map(BuildSlot::halfTheSlot)

tasks.withType<Test>().configureEach {
  maxHeapSize = testMaxHeapSize
  maxParallelForks = testForks.get()
}

pluginManager.withPlugin("conventions.test-tiers") {
  val screenTestTiers = tasks.register<ScreenTestTiersTask>("checkScreenTestsAreHeavy") {
    group = "verification"
    description = "Fails on a JVM test that draws Compose UI but would run in fastTest."
    val fastTest = tasks.named<Test>("fastTest").get()
    testClasspath.from(fastTest.classpath)
    fastTierExcludedTags.set((fastTest.options as JUnitPlatformOptions).excludeTags)
    report.set(layout.buildDirectory.file("reports/screen-test-tiers.txt"))
  }

  tasks.named { it == "check" || it == "fastCheck" }.configureEach { dependsOn(screenTestTiers) }
}
