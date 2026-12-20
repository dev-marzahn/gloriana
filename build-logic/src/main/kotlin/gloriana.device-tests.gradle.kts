import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
  extensions.getByType<KotlinMultiplatformExtension>().targets
    .withType<KotlinMultiplatformAndroidLibraryTarget>()
    .configureEach {
      withDeviceTest {
        instrumentationRunner = ANDROID_TEST_RUNNER
      }
    }
}
