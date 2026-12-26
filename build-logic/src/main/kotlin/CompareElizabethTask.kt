import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import javax.inject.Inject

@CacheableTask
abstract class CompareElizabethTask : DefaultTask() {
  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val script: RegularFileProperty

  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val pinnedVersion: RegularFileProperty

  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val comparedFiles: RegularFileProperty

  @get:Internal
  abstract val repository: DirectoryProperty

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  val checkedInFiles: Provider<List<RegularFile>>
    get() = comparedFiles.zip(repository) { list, root ->
      list.asFile.readLines().map { root.file(it.substringAfter(' ')) }
    }

  @get:OutputFile
  abstract val matchedVersion: RegularFileProperty

  @get:Inject
  abstract val execOperations: ExecOperations

  @TaskAction
  fun compare() {
    val errors = ByteArrayOutputStream()
    val result = execOperations.exec {
      workingDir(repository)
      commandLine("bash", script.get().asFile.path)
      environment.remove("ELIZABETH_SOURCE")
      errorOutput = errors
      isIgnoreExitValue = true
    }
    if (result.exitValue != 0) {
      throw GradleException("The comparison with the pinned Elizabeth Design release failed:\n$errors")
    }
    pinnedVersion.get().asFile.copyTo(matchedVersion.get().asFile, overwrite = true)
  }
}
