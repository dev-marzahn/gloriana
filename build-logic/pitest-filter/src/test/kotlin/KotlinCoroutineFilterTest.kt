import dev.marzahn.gloriana.pitest.KotlinCoroutineFilterFactory
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.pitest.bytecode.analysis.ClassTree
import org.pitest.mutationtest.engine.Location
import org.pitest.mutationtest.engine.MutationDetails
import org.pitest.mutationtest.engine.MutationIdentifier
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class SuspendFixture {
  suspend fun compute(input: Int): String {
    val value = suspendStep(input)
    return if (value > 0) "positive:$value" else "non-positive"
  }

  private suspend fun suspendStep(value: Int): Int =
    suspendCoroutineUninterceptedOrReturn { cont: Continuation<Int> ->
      cont.resumeWith(Result.success(value + 1))
      COROUTINE_SUSPENDED
    }
}

class KotlinCoroutineFilterTest {
  @Test
  fun filtersCoroutineSuspendedPlumbingWhileKeepingRealBranches() {
    val classBytes = SuspendFixture::class.java
      .getResourceAsStream("SuspendFixture.class")!!
      .use { it.readBytes() }
    val classTree = ClassTree.fromBytes(classBytes)
    val computeMethod = classTree.methods().first { it.rawNode().name == "compute" }
    val location = computeMethod.asLocation()

    val instructions = computeMethod.instructions()
    val jumpIndices = instructions.indices.filter { instructions[it] is JumpInsnNode }
    val returnIndices = instructions.indices.filter {
      instructions[it] is InsnNode && instructions[it].opcode == Opcodes.ARETURN
    }

    assertTrue(jumpIndices.size >= 2)
    assertTrue(returnIndices.size >= 2)

    val mutations = (jumpIndices + returnIndices).map { index -> mutationAt(location, index) }
    val interceptor = KotlinCoroutineFilterFactory().createInterceptor(null)
    interceptor.begin(classTree)
    val remaining = interceptor.intercept(mutations, null)
    interceptor.end()

    val remainingIndices = remaining.map { it.firstIndex }.toSet()
    val filteredOut = (jumpIndices + returnIndices).filterNot { it in remainingIndices }

    assertEquals(2, filteredOut.size)
    assertTrue(remainingIndices.any { it in jumpIndices })
    assertTrue(remainingIndices.any { it in returnIndices })
  }

  private fun mutationAt(location: Location, index: Int): MutationDetails =
    MutationDetails(
      MutationIdentifier(location, index, "test-mutator"),
      "KotlinCoroutineFilterTest.kt",
      "test mutation",
      1,
      0,
    )
}
