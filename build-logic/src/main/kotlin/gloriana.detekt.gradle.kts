import dev.detekt.gradle.Detekt

plugins {
  id("dev.detekt")
}

tasks.withType<Detekt>().configureEach {
  exclude("**/dev/marzahn/gloriana/ui/theme/ElizabethTokens.kt")
}

dependencies {
  detektPlugins(project(":detektRules"))
  detektPlugins(conventionsCatalog.library("compose-rules-detekt"))
}
