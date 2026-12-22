import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.URLClassLoader
import java.util.zip.ZipFile

private const val CLASS_SUFFIX = ".class"

internal data class Member(val owner: String, val name: String, val descriptor: String)

internal fun ClassNode.member(method: MethodNode) = Member(name, method.name, method.desc)

internal val ClassNode.isAbstract get() = access and Opcodes.ACC_ABSTRACT != 0

internal class CompiledClasses(classpath: Iterable<File>, packagePath: String) {
  private val byName: Map<String, ClassNode> =
    classpath.flatMap { it.classesUnder(packagePath) }.asReversed().associateBy { it.name }

  private val directSubtypes: Map<String, List<ClassNode>> =
    byName.values.flatMap { type -> type.directSupertypes().map { it to type } }.groupBy({ it.first }, { it.second })

  val all: Collection<ClassNode> get() = byName.values

  operator fun get(name: String): ClassNode? = byName[name]

  fun withSupertypes(type: ClassNode): Set<ClassNode> =
    reachableFrom(listOf(type)) { it.directSupertypes().mapNotNull(byName::get) }

  fun withSubtypes(type: ClassNode): Set<ClassNode> =
    reachableFrom(listOf(type)) { directSubtypes[it.name].orEmpty() }
}

internal class LoadableClasses(classpath: Iterable<File>) : Closeable {
  private val loader = URLClassLoader(classpath.map { it.toURI().toURL() }.toTypedArray(), null)
  private val byName = mutableMapOf<String, ClassNode?>()

  operator fun get(name: String): ClassNode? =
    byName.getOrPut(name) { loader.getResourceAsStream("$name$CLASS_SUFFIX")?.use(::readClass) }

  fun withSupertypes(type: ClassNode): Set<ClassNode> =
    reachableFrom(listOf(type)) { it.directSupertypes().mapNotNull(::get) }

  override fun close() = loader.close()
}

private fun ClassNode.directSupertypes(): List<String> = listOfNotNull(superName) + interfaces

private fun File.classesUnder(packagePath: String): List<ClassNode> = when {
  isDirectory -> resolve(packagePath).walkTopDown()
    .filter { it.isFile && it.name.endsWith(CLASS_SUFFIX) }
    .map { file -> file.inputStream().use(::readClass) }
    .toList()

  isFile -> ZipFile(this).use { archive ->
    archive.entries().asSequence()
      .filter { it.name.startsWith("$packagePath/") && it.name.endsWith(CLASS_SUFFIX) }
      .map { entry -> archive.getInputStream(entry).use(::readClass) }
      .toList()
  }

  else -> emptyList()
}

private fun readClass(bytes: InputStream): ClassNode =
  ClassNode().also { ClassReader(bytes).accept(it, ClassReader.SKIP_FRAMES) }
