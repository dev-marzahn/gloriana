plugins {
  id("conventions.android-smoke-test")
  id("gloriana.smoke-test")
  id("gloriana.detekt")
}

android {
  namespace = "dev.marzahn.gloriana.walk"
  targetProjectPath = projects.androidApp.path
  testOptions.animationsDisabled = true
}

dependencies {
  implementation(conventions.androidx.test.ext.junit)
  implementation(conventions.androidx.test.runner)
  implementation(conventions.androidx.test.uiautomator)
}
