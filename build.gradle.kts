plugins {
  base
  id("conventions.kmp-library") apply false
  id("conventions.android-app") apply false
  id("conventions.android-smoke") apply false
  id("conventions.android-smoke-test") apply false
  id("conventions.kotlin-jvm") apply false
  id("conventions.affected-check")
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

tasks.register("deviceTest") {
  group = "verification"
  description = "Runs the instrumented tests for the Android app and KMP libraries."
  dependsOn(
    ":androidApp:connectedCheck",
    ":sharedUI:androidConnectedCheck",
    ":sharedLogic:androidConnectedCheck",
  )
}

project(":sharedUI").tasks.matching { it.name == "connectedAndroidDeviceTest" }.configureEach {
  mustRunAfter(":sharedLogic:connectedAndroidDeviceTest")
}

project(":androidApp").tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach {
  mustRunAfter(":sharedUI:connectedAndroidDeviceTest", ":sharedLogic:connectedAndroidDeviceTest")
}

tasks.wrapper {
  gradleVersion = conventions.versions.gradle.get()
}
