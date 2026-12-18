plugins {
  base
  id("gloriana.pitest-root")
  id("gloriana.test-tiers-root")
}

tasks.check {
  dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
