import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

internal const val CONSTRUCTOR = "<init>"
internal const val STATIC_INITIALIZER = "<clinit>"

private const val COMPOSE_UI = "androidx/compose/ui/"

private val DrawingTypes = setOf(
  "androidx/compose/ui/ImageComposeScene",
  "androidx/compose/ui/awt/ComposeDialog",
  "androidx/compose/ui/awt/ComposePanel",
  "androidx/compose/ui/awt/ComposeWindow",
  "androidx/compose/ui/test/DesktopComposeUiTest",
  "androidx/compose/ui/test/SkikoComposeUiTest",
)

private val DrawingFunction = Regex(
  "run\\w*ComposeUiTest|create\\w*ComposeRule|renderComposeScene|(Canvas|Platform)LayersComposeScene|" +
    "application|launchApplication|awaitApplication|singleWindowApplication(WithAppScope)?",
)

internal data class DrawingSite(val entryPoint: String, val file: String?, val line: Int)

internal class DrawingCode(private val classes: CompiledClasses, private val loadable: LoadableClasses) {
  private val callers = mutableMapOf<Member, MutableSet<Member>>()
  private val sites = mutableMapOf<Member, DrawingSite>()
  private val libraryCallbacks = mutableMapOf<String, List<Member>>()

  init {
    classes.all.forEach { type -> type.methods.forEach { MethodBody(type, it).record() } }
    spreadSitesToCallers()
  }

  fun siteReachedFrom(member: Member): DrawingSite? = sites[member]

  private fun spreadSitesToCallers() {
    val pending = ArrayDeque(sites.keys)
    while (pending.isNotEmpty()) {
      val callee = pending.removeFirst()
      callers[callee].orEmpty().filterTo(pending) { sites.putIfAbsent(it, sites.getValue(callee)) == null }
    }
  }

  private fun recordCall(caller: Member, callee: Member) {
    callers.getOrPut(callee, ::mutableSetOf) += caller
  }

  private fun libraryCallbacksOf(typeName: String): List<Member> = libraryCallbacks.getOrPut(typeName) {
    classes[typeName]?.let(::methodsLibrariesCanCall).orEmpty()
  }

  private fun methodsLibrariesCanCall(type: ClassNode): List<Member> {
    val declaredByLibraries = loadable.withSupertypes(type)
      .filter { classes[it.name] == null }
      .flatMap { library -> library.methods.filter { it.isInherited }.map { it.name to it.desc } }
      .toSet()
    return classes.withSupertypes(type)
      .flatMap { declaring -> declaring.methods.filter { it.isInherited }.map(declaring::member) }
      .distinctBy { it.name to it.descriptor }
      .filter { (it.name to it.descriptor) in declaredByLibraries }
  }

  private inner class MethodBody(private val type: ClassNode, private val method: MethodNode) {
    private val self = type.member(method)
    private val typesBeingCreated = ArrayDeque<String>()
    private var line = 0

    fun record() {
      for (instruction in method.instructions) {
        when (instruction) {
          is LineNumberNode -> line = instruction.line
          is TypeInsnNode -> if (instruction.opcode == Opcodes.NEW) typesBeingCreated += instruction.desc
          is MethodInsnNode -> recordInvocation(instruction)
          is InvokeDynamicInsnNode -> recordLambda(instruction)
          is FieldInsnNode -> recordFieldAccess(instruction)
        }
      }
    }

    private fun recordInvocation(instruction: MethodInsnNode) {
      val callee = Member(instruction.owner, instruction.name, instruction.desc)
      val isDispatched = instruction.opcode == Opcodes.INVOKEVIRTUAL || instruction.opcode == Opcodes.INVOKEINTERFACE
      recordUse(self, callee, isDispatched)
      if (instruction.opcode == Opcodes.INVOKESTATIC) recordInitializationOf(callee.owner)
      if (callee.name == CONSTRUCTOR && callee.owner == typesBeingCreated.lastOrNull()) {
        typesBeingCreated.removeLast()
        recordInitializationOf(callee.owner)
        val user = userOfValueFrom(instruction)
        libraryCallbacksOf(callee.owner).forEach { recordCall(user, it) }
      }
    }

    private fun recordLambda(instruction: InvokeDynamicInsnNode) {
      val user = userOfValueFrom(instruction)
      instruction.bsmArgs.filterIsInstance<Handle>().forEach { body ->
        val isDispatched = body.tag == Opcodes.H_INVOKEVIRTUAL || body.tag == Opcodes.H_INVOKEINTERFACE
        recordUse(user, Member(body.owner, body.name, body.desc), isDispatched)
      }
    }

    private fun recordFieldAccess(instruction: FieldInsnNode) {
      if (!instruction.isWrite) recordCall(userOfValueFrom(instruction), instruction.field)
      if (instruction.opcode == Opcodes.GETSTATIC) recordInitializationOf(instruction.owner)
    }

    private fun recordInitializationOf(typeName: String) {
      recordCall(self, Member(typeName, STATIC_INITIALIZER, "()V"))
    }

    private fun recordUse(user: Member, callee: Member, isDispatched: Boolean) {
      callee.drawingEntryPoint()?.let { sites.putIfAbsent(user, DrawingSite(it, type.sourceFile, line)) }
      classes.implementationsOf(callee, isDispatched).forEach { recordCall(user, it) }
    }

    private fun userOfValueFrom(instruction: AbstractInsnNode): Member {
      val consumer = generateSequence(instruction.next) { it.next }.firstOrNull { !it.passesValueOn }
      return (consumer as? FieldInsnNode)?.takeIf { it.isWrite && classes[it.owner] != null }?.field ?: self
    }
  }
}

private val MethodNode.isInherited
  get() = name != CONSTRUCTOR && access and (Opcodes.ACC_STATIC or Opcodes.ACC_PRIVATE) == 0

private val FieldInsnNode.field get() = Member(owner, name, desc)

private val FieldInsnNode.isWrite get() = opcode == Opcodes.PUTFIELD || opcode == Opcodes.PUTSTATIC

private val AbstractInsnNode.passesValueOn
  get() = opcode == -1 || opcode == Opcodes.CHECKCAST ||
    this is MethodInsnNode && owner == "kotlin/LazyKt" && name == "lazy"

private fun CompiledClasses.implementationsOf(callee: Member, isDispatched: Boolean): List<Member> {
  val receiver = this[callee.owner] ?: return emptyList()
  val inherited = withSupertypes(receiver).firstNotNullOfOrNull { it.declared(callee) }
  val overrides = if (isDispatched) withSubtypes(receiver).mapNotNull { it.declared(callee) } else emptyList()
  return listOfNotNull(inherited) + overrides
}

private fun ClassNode.declared(callee: Member): Member? =
  methods.firstOrNull { it.name == callee.name && it.desc == callee.descriptor }?.let(::member)

private fun Member.drawingEntryPoint(): String? = when {
  name == CONSTRUCTOR -> owner.takeIf { it in DrawingTypes }?.substringAfterLast('/')
  owner.startsWith(COMPOSE_UI) -> name.substringBefore('$').substringBefore('-').takeIf(DrawingFunction::matches)
  else -> null
}
