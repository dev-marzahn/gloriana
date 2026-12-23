plugins {
  id("com.android.test")
}

tasks.register("fastCheck") {
  group = "verification"
  description = "Runs this module's checks, none of which needs a device."
}
