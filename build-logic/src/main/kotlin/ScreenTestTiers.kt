import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import java.io.File

private const val PROJECT_CLASSES = "dev/marzahn/gloriana"

fun drawingTestsInFastTier(classpath: Iterable<File>, excludedTags: Set<String>): List<String> =
  LoadableClasses(classpath).use { loadable ->
    val classes = CompiledClasses(classpath, PROJECT_CLASSES)
    val drawingCode = DrawingCode(classes, loadable)
    JUnitTests(classes, loadable).all()
      .filter { test -> test.tags.none { it in excludedTags } }
      .mapNotNull { test ->
        test.runs.firstNotNullOfOrNull(drawingCode::siteReachedFrom)
          ?.let { "${test.name} (${it.entryPoint} at ${it.file}:${it.line})" }
      }
      .sorted()
  }

@CacheableTask
abstract class ScreenTestTiersTask : DefaultTask() {
  @get:Classpath
  abstract val testClasspath: ConfigurableFileCollection

  @get:Input
  abstract val fastTierExcludedTags: SetProperty<String>

  @get:OutputFile
  abstract val report: RegularFileProperty

  @TaskAction
  fun check() {
    val found = drawingTestsInFastTier(testClasspath, fastTierExcludedTags.get())
    report.get().asFile.writeText(found.joinToString("\n"))
    if (found.isNotEmpty()) {
      throw GradleException(
        "These tests draw Compose UI but would run in the fast tier. Add @HeavyUi " +
          "(dev.marzahn.gloriana.logic.testing) to each function, or to its class if every test in it draws:\n" +
          found.joinToString("\n") { "  $it" },
      )
    }
  }
}
