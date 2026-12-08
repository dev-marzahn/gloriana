import org.jetbrains.compose.desktop.application.tasks.AbstractProguardTask

plugins {
  id("org.jetbrains.compose")
  id("org.jetbrains.kotlin.plugin.compose")
}

tasks.withType<AbstractProguardTask>().configureEach {
  doLast(StripJarSignaturesAction(destinationDir))
}
