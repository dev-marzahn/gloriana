plugins {
  id("dev.detekt")
}

detekt {
  buildUponDefaultConfig = true
  parallel = true
  config.setFrom(isolated.rootProject.projectDirectory.file("config/detekt/detekt.yml"))
  source.setFrom(layout.projectDirectory.dir("src"))
  basePath.unsetConvention()
}

dependencies {
  detektPlugins(catalog.library("compose-rules-detekt"))
}

tasks.named { it == TestTiers.FAST_CHECK_TASK }.configureEach {
  dependsOn(tasks.named("detekt"))
}
