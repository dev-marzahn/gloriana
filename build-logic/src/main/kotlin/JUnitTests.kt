import org.objectweb.asm.Type
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode

private const val TESTABLE = "Lorg/junit/platform/commons/annotation/Testable;"
private const val NESTED = "Lorg/junit/jupiter/api/Nested;"
private const val TAG = "Lorg/junit/jupiter/api/Tag;"

private val LifecycleAnnotations =
  setOf("BeforeAll", "BeforeEach", "AfterEach", "AfterAll").map { "Lorg/junit/jupiter/api/$it;" }

internal class JUnitTest(val name: String, val tags: Set<String>, val runs: List<Member>)

internal class JUnitTests(private val classes: CompiledClasses, private val loadable: LoadableClasses) {
  fun all(): List<JUnitTest> = classes.all.filterNot { it.isAbstract }.flatMap(::testsIn)

  private fun testsIn(type: ClassNode): List<JUnitTest> {
    val tests = classes.withSupertypes(type)
      .flatMap { declaring -> declaring.methods.filter { it.has(TESTABLE) }.map { declaring.member(it) to it } }
      .distinctBy { (member) -> member.name to member.descriptor }
    if (tests.isEmpty()) return emptyList()

    val surroundings = reachableFrom(listOf(type), ::classAroundNested).flatMap(classes::withSupertypes)
    val classTags = surroundings.flatMap { tagsIn(it.visibleAnnotations) }.toSet()
    val setUp = surroundings.flatMap { around -> around.methods.filter { it.runsAroundTests() }.map(around::member) }
    return tests.map { (member, method) ->
      JUnitTest(
        name = "${type.name.replace('/', '.')} > ${member.name}",
        tags = classTags + tagsIn(method.visibleAnnotations),
        runs = listOf(member) + setUp,
      )
    }
  }

  private fun classAroundNested(type: ClassNode): List<ClassNode> {
    if (type.visibleAnnotations.orEmpty().none { it.desc == NESTED }) return emptyList()
    val outerName = type.innerClasses.firstOrNull { it.name == type.name }?.outerName
    return listOfNotNull(outerName?.let(classes::get))
  }

  private fun MethodNode.runsAroundTests() =
    name == CONSTRUCTOR || name == STATIC_INITIALIZER || LifecycleAnnotations.any { has(it) }

  private fun MethodNode.has(annotation: String) =
    loadable.withMetaAnnotations(visibleAnnotations).any { it.desc == annotation }

  private fun tagsIn(direct: List<AnnotationNode>?): List<String> = loadable.withMetaAnnotations(direct)
    .filter { it.desc == TAG }
    .map { tag -> tag.values[tag.values.indexOf("value") + 1] as String }
}

private fun LoadableClasses.withMetaAnnotations(direct: List<AnnotationNode>?): Set<AnnotationNode> =
  reachableFrom(direct.withRepeated()) {
    this[Type.getType(it.desc).internalName]?.visibleAnnotations.withRepeated()
  }

private fun List<AnnotationNode>?.withRepeated(): List<AnnotationNode> = orEmpty().flatMap { annotation ->
  val repeated = annotation.values.orEmpty().filterIsInstance<List<*>>().flatten().filterIsInstance<AnnotationNode>()
  listOf(annotation) + repeated
}
