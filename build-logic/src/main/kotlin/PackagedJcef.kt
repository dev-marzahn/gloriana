import org.gradle.api.Action
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import java.io.File

internal fun checkAppsHaveJcef(appsDir: File, platform: JbrPlatform) {
  val apps = appsDir.listFiles { file -> file.isDirectory }.orEmpty()
  check(apps.isNotEmpty()) { "Expected a packaged app in $appsDir" }
  apps.map { File(it, platform.jcefLibraryInApp) }.forEach { library ->
    check(library.exists()) { "The packaged app's runtime lacks its JCEF library ${library.name}: expected it at $library" }
  }
}

class CheckAppsHaveJcefAction(
  private val appsDir: DirectoryProperty,
  private val platform: JbrPlatform,
) : Action<Task> {
  override fun execute(task: Task) {
    checkAppsHaveJcef(appsDir.get().asFile, platform)
  }
}
