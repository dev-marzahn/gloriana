import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.named
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.io.File

private val appImageTasks = listOf("createDistributableImpl", "createReleaseDistributableImpl")

class CopyMacJcefFrameworksAction(
  private val jbrRoot: File,
  private val appBundle: Provider<Directory>,
) : Action<Task> {
  override fun execute(task: Task) {
    val bundle = appBundle.get().asFile
    check(bundle.isDirectory) { "Expected macOS app bundle at ${bundle.absolutePath}" }
    JbrNativeFiles.copyMacFrameworksIntoApp(jbrRoot, bundle)
  }
}

fun Project.addJcefFrameworksToMacApps(jbr: JbrLayout) {
  appImageTasks.map { tasks.named<AbstractJPackageTask>(it) }.forEach { appImage ->
    appImage.configure {
      if (jbr.platform.isMac) {
        doLast(CopyMacJcefFrameworksAction(jbr.rootDir, destinationDir.dir(packageName.map { "$it.app" })))
      }
    }
  }
}
