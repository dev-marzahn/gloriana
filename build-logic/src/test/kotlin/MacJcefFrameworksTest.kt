import org.gradle.api.InvalidUserDataException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MacJcefFrameworksTest {
  @Test
  fun anAppImageTaskOfAnotherTypeFailsTheBuild(@TempDir tempDir: File) {
    val project = ProjectBuilder.builder().withProjectDir(tempDir).build()
    project.tasks.register("createDistributableImpl")
    project.tasks.register("createReleaseDistributableImpl")
    val jbr = JbrProvisioner.layout(tempDir, "1.0-b1", "a".repeat(128), JbrPlatform.MacArm64)

    assertFailsWith<InvalidUserDataException> { project.addJcefFrameworksToMacApps(jbr) }
  }
}
