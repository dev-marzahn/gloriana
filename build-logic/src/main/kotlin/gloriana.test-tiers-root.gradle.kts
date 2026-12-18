tasks.register(TestTiers.FAST_CHECK_TASK) {
  group = "verification"
  description = "Compiles every module for every target and runs detekt and fast-tier tests."
  dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
