import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.newInstance
import org.gradle.process.ExecOperations
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.io.File
import javax.inject.Inject

private const val AD_HOC_IDENTITY = "-"

private val appImageTasks = listOf("createDistributableImpl", "createReleaseDistributableImpl")

abstract class CopyMacJcefFrameworksAction @Inject constructor(
  private val jbrRoot: File,
  private val appBundle: Provider<Directory>,
) : Action<Task> {
  @get:Inject
  abstract val execOperations: ExecOperations

  override fun execute(task: Task) {
    val bundle = appBundle.get().asFile
    check(bundle.isDirectory) { "Expected macOS app bundle at ${bundle.absolutePath}" }
    JbrNativeFiles.copyMacFrameworksIntoApp(jbrRoot, bundle, execOperations)
  }
}

abstract class SignMacAppAction @Inject constructor(
  private val appBundle: Provider<Directory>,
  private val appEntitlements: Provider<RegularFile>,
  private val runtimeEntitlements: Provider<RegularFile>,
) : Action<Task> {
  @get:Inject
  abstract val execOperations: ExecOperations

  override fun execute(task: Task) {
    val app = appBundle.get().asFile
    signAdHoc(File(app, "Contents/runtime"), runtimeEntitlements.get().asFile)
    signAdHoc(app, appEntitlements.get().asFile)
  }

  private fun signAdHoc(bundle: File, entitlements: File) {
    execOperations.exec {
      executable("codesign")
      args("--force", "--sign", AD_HOC_IDENTITY)
      args("--options", "runtime")
      args("--entitlements", entitlements)
      args(bundle)
    }
  }
}

fun Project.addJcefFrameworksToMacApps(jbr: JbrLayout) {
  appImageTasks.map { tasks.named<AbstractJPackageTask>(it) }.forEach { appImage ->
    appImage.configure {
      if (jbr.platform.isMac) {
        val appBundle = destinationDir.dir(packageName.map { "$it.app" })
        doLast(project.objects.newInstance<CopyMacJcefFrameworksAction>(jbr.rootDir, appBundle))
        doLast(
          project.objects.newInstance<SignMacAppAction>(appBundle, macEntitlementsFile, macRuntimeEntitlementsFile),
        )
      }
    }
  }
}
