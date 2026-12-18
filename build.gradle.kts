plugins {
  base
  id("gloriana.test-tiers-root")
}

tasks.check {
  dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
