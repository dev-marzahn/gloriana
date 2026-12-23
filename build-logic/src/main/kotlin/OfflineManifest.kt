import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private val NETWORK_PERMISSIONS = setOf(
  "android.permission.INTERNET",
  "android.permission.ACCESS_LOCAL_NETWORK",
)

private val PERMISSION_TAGS = listOf("uses-permission", "uses-permission-sdk-23")

fun networkPermissionsIn(manifest: File): List<String> {
  val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
  return PERMISSION_TAGS
    .map(document::getElementsByTagName)
    .flatMap { nodes -> (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("android:name").nodeValue } }
    .filter { it in NETWORK_PERMISSIONS }
}

abstract class OfflineManifestTask : DefaultTask() {
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val merged: RegularFileProperty

  @get:OutputFile
  abstract val offline: RegularFileProperty

  @TaskAction
  fun passOnlyAnOfflineManifest() {
    val manifest = merged.get().asFile
    val found = networkPermissionsIn(manifest)
    if (found.isNotEmpty()) throw GradleException("The smoke build must not reach a network, but it asks for $found")
    manifest.copyTo(offline.get().asFile, overwrite = true)
  }
}
