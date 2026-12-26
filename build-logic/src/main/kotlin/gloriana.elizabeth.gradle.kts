private val root = isolated.rootProject.projectDirectory

val compareElizabeth = tasks.register<CompareElizabethTask>("compareElizabeth") {
  group = "verification"
  description = "Compares the tokens, fonts, licences and launch colours with the pinned Elizabeth Design release."
  repository.set(root)
  script.set(root.file("build-logic/elizabeth.sh"))
  pinnedVersion.set(root.file("build-logic/elizabeth.version"))
  comparedFiles.set(root.file("build-logic/elizabeth.files"))
  matchedVersion.set(layout.buildDirectory.file("elizabeth/matched.version"))
}

tasks.named { it == "check" || it == "fastCheck" }.configureEach { dependsOn(compareElizabeth) }
