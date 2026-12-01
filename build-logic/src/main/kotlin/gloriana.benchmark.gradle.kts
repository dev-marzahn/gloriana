import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
  id("org.jetbrains.kotlin.plugin.allopen")
  id("org.jetbrains.kotlinx.benchmark")
}

allOpen {
  annotation("org.openjdk.jmh.annotations.State")
}

extensions.configure<KotlinMultiplatformExtension> {
  jvm {
    compilations.create("benchmark") {
      associateWith(this@jvm.compilations.getByName("main"))
      defaultSourceSet.dependencies {
        implementation(catalog.library("kotlinx-benchmark-runtime"))
      }
    }
  }
}

benchmark {
  targets {
    register("jvmBenchmark")
  }
}
