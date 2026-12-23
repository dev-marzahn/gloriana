import com.android.build.api.variant.FilterConfiguration

plugins {
  id("conventions.android-app")
  id("conventions.android-smoke")
  alias(conventions.plugins.kotlin.compose)
  id("gloriana.android-app")
  id("gloriana.offline-smoke")
  id("gloriana.detekt")
  id("gloriana.test-jvm")
  id("gloriana.no-http-logging")
}

android {
  namespace = "dev.marzahn.gloriana.android"

  defaultConfig {
    applicationId = "dev.marzahn.gloriana"
    versionCode = appVersion.code
    versionName = appVersion.versionName
  }
  splits {
    abi {
      isEnable = true
      reset()
      include(*Abi.entries.map { it.id }.toTypedArray())
      isUniversalApk = false
    }
  }
  lint {
    disable += "ChromeOsAbiSupport"
  }
  buildTypes {
    debug {
      applicationIdSuffix = ".debug"
    }
  }
}

androidComponents {
  onVariants { variant ->
    variant.outputs.forEach { output ->
      val abiId = output.filters.single { it.filterType == FilterConfiguration.FilterType.ABI }.identifier
      output.versionCode.set(appVersion.codeFor(Abi.of(abiId)))
    }
  }
}

val stringsFiles = mapOf(
  "gloriana.launcherStrings" to layout.projectDirectory.file("src/main/res/values/strings.xml"),
  "gloriana.uiStrings" to
    isolated.rootProject.projectDirectory.file("sharedUI/src/commonMain/composeResources/values/strings.xml"),
  "gloriana.androidColors" to layout.projectDirectory.file("src/main/res/values/colors.xml"),
)

tasks.withType<Test>().configureEach {
  stringsFiles.forEach { (name, file) -> jvmArgumentProviders += SystemPropertyFile(name, file, workingDir) }
}

dependencies {
  implementation(projects.sharedUI)
  implementation(conventions.androidx.activity.compose)
  implementation(conventions.koin.android)
  implementation(conventions.kotlinx.serialization.json)

  "smokeImplementation"(conventions.ktor.client.okhttp)

  testImplementation(conventions.koin.test)
  testImplementation(conventions.kotlinx.coroutines.test)

  androidTestImplementation(conventions.kotlin.test)
  androidTestImplementation(conventions.androidx.test.runner)
  androidTestImplementation(conventions.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.espresso.core)
  androidTestImplementation(conventions.compose.ui.test.junit4)
  androidTestImplementation(conventions.compose.components.resources)
  androidTestImplementation(conventions.compose.foundation)
}
