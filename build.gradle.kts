plugins {
  base
  id("conventions.kmp-library") apply false
  id("conventions.android-app") apply false
  id("conventions.kotlin-jvm") apply false
}

private val buildLogicCheck = gradle.includedBuild("build-logic").task(":check")

tasks.check {
  dependsOn(buildLogicCheck)
}

tasks.register("fastCheck") {
  group = "verification"
  description = "Runs build-logic's checks; every module adds its own fastCheck."
  dependsOn(buildLogicCheck)
}

tasks.wrapper {
  gradleVersion = conventions.versions.gradle.get()
}
