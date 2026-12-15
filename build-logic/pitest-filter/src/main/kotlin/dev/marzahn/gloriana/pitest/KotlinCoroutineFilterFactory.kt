package dev.marzahn.gloriana.pitest

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.VarInsnNode
import org.pitest.bytecode.analysis.ClassTree
import org.pitest.bytecode.analysis.MethodTree
import org.pitest.mutationtest.build.InterceptorParameters
import org.pitest.mutationtest.build.InterceptorType
import org.pitest.mutationtest.build.MutationInterceptor
import org.pitest.mutationtest.build.MutationInterceptorFactory
import org.pitest.mutationtest.engine.Location
import org.pitest.mutationtest.engine.Mutater
import org.pitest.mutationtest.engine.MutationDetails
import org.pitest.plugin.Feature

class KotlinCoroutineFilterFactory : MutationInterceptorFactory {
  override fun description(): String = "Kotlin coroutine state-machine plumbing filter"

  override fun createInterceptor(params: InterceptorParameters?): MutationInterceptor =
    CoroutinePlumbingInterceptor()

  override fun provides(): Feature =
    Feature.named("FKOTLINCOROUTINE")
      .withDescription("Filters mutations on Kotlin suspend state-machine COROUTINE_SUSPENDED checks and returns")
      .withOnByDefault(true)

  private class CoroutinePlumbingInterceptor : MutationInterceptor {
    private val ignoredIndices = mutableMapOf<Location, Set<Int>>()

    override fun type(): InterceptorType = InterceptorType.FILTER

    override fun begin(clazz: ClassTree) {
      ignoredIndices.clear()
      for (method in clazz.methods()) {
        val indices = coroutineSuspendedIndices(method)
        if (indices.isNotEmpty()) {
          ignoredIndices[method.asLocation()] = indices
        }
      }
    }

    override fun intercept(
      mutations: Collection<MutationDetails>,
      m: Mutater?,
    ): Collection<MutationDetails> {
      if (ignoredIndices.isEmpty()) {
        return mutations
      }
      return mutations.filterNot { isIgnored(it) }
    }

    override fun end() {
      ignoredIndices.clear()
    }

    private fun isIgnored(mutation: MutationDetails): Boolean =
      ignoredIndices[mutation.id.location]?.contains(mutation.firstIndex) == true

    private fun coroutineSuspendedIndices(method: MethodTree): Set<Int> {
      val instructions = method.instructions()
      val suspendedSlots = mutableSetOf<Int>()
      for (index in instructions.indices) {
        if (isCoroutineSuspendedCall(instructions[index])) {
          val next = nextRealInstruction(instructions, index)
          if (next is VarInsnNode && next.opcode == Opcodes.ASTORE) {
            suspendedSlots += next.`var`
          }
        }
      }

      val ignored = mutableSetOf<Int>()
      for (index in instructions.indices) {
        if (isSuspendedCheckOrReturn(instructions[index])) {
          val prev = previousRealInstruction(instructions, index)
          if (loadsSuspendedSentinel(prev, suspendedSlots)) {
            ignored += index
          }
        }
      }
      return ignored
    }

    private fun isSuspendedCheckOrReturn(insn: AbstractInsnNode): Boolean =
      when (insn) {
        is JumpInsnNode -> insn.opcode == Opcodes.IF_ACMPNE || insn.opcode == Opcodes.IF_ACMPEQ
        is InsnNode -> insn.opcode == Opcodes.ARETURN
        else -> false
      }

    private fun loadsSuspendedSentinel(insn: AbstractInsnNode?, suspendedSlots: Set<Int>): Boolean {
      if (insn == null) {
        return false
      }
      if (isCoroutineSuspendedCall(insn)) {
        return true
      }
      return insn is VarInsnNode && insn.opcode == Opcodes.ALOAD && insn.`var` in suspendedSlots
    }

    private fun isCoroutineSuspendedCall(insn: AbstractInsnNode): Boolean =
      insn is MethodInsnNode &&
        insn.opcode == Opcodes.INVOKESTATIC &&
        insn.owner == INTRINSICS_OWNER &&
        insn.name == COROUTINE_SUSPENDED_METHOD

    private fun nextRealInstruction(instructions: List<AbstractInsnNode>, index: Int): AbstractInsnNode? =
      ((index + 1) until instructions.size)
        .asSequence()
        .map { instructions[it] }
        .firstOrNull { it.opcode >= 0 }

    private fun previousRealInstruction(instructions: List<AbstractInsnNode>, index: Int): AbstractInsnNode? =
      ((index - 1) downTo 0)
        .asSequence()
        .map { instructions[it] }
        .firstOrNull { it.opcode >= 0 }
  }

  private companion object {
    const val INTRINSICS_OWNER = "kotlin/coroutines/intrinsics/IntrinsicsKt"
    const val COROUTINE_SUSPENDED_METHOD = "getCOROUTINE_SUSPENDED"
  }
}
