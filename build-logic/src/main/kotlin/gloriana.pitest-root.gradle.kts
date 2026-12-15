val mutation = tasks.register("mutation") {
  group = "verification"
  description = "Runs PIT mutation testing across every module with JVM tests."
}

subprojects {
  pluginManager.withPlugin("gloriana.pitest") {
    mutation.configure {
      dependsOn(tasks.named("pitest"))
    }
  }
}
