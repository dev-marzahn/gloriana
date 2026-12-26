import com.android.build.api.artifact.SingleArtifact

plugins {
  id("com.android.application")
}

androidComponents {
  onVariants(selector().withBuildType("smoke")) { variant ->
    val checkManifest = tasks.register<OfflineManifestTask>("checkSmokeManifestIsOffline")
    variant.artifacts.use(checkManifest)
      .wiredWithFiles(OfflineManifestTask::merged, OfflineManifestTask::offline)
      .toTransform(SingleArtifact.MERGED_MANIFEST)
  }
}
