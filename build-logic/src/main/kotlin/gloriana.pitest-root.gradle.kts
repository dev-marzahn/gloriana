val mutation = tasks.register("mutation") {
  group = "verification"
  description = "Runs PIT mutation testing in the modules MUTATION_MODULES names, or every module with JVM tests."
}

val mutationModules = providers.environmentVariable(PitestConfig.MODULES_ENV)
  .map(PitestConfig::parseList)
  .orElse(emptySet())

subprojects {
  pluginManager.withPlugin("gloriana.pitest") {
    if (PitestConfig.runsIn(mutationModules.get(), path)) {
      mutation.configure {
        dependsOn(tasks.named("pitest"))
      }
    }
  }
}
