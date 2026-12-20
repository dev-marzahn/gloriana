plugins {
  id("conventions.kotlin-jvm")
  alias(conventions.plugins.kotlin.serialization)
  id("gloriana.detekt")
  id("gloriana.test-jvm")
  application
}

application {
  mainClass = "dev.marzahn.gloriana.stubhost.MainKt"
}

dependencies {
  implementation(conventions.ktor.server.core)
  implementation(conventions.ktor.server.cio)
  implementation(conventions.kotlinx.serialization.json)
  testImplementation(conventions.ktor.server.test.host)
}
