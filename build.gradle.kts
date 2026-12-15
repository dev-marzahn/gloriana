plugins {
  base
  id("gloriana.pitest-root")
}

tasks.check {
  dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
