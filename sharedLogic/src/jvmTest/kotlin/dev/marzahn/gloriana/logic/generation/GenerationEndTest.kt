package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import kotlin.test.Test
import kotlin.test.assertEquals

class GenerationEndTest {
  @Test
  fun onlyACompletedReplyCommitsWhatItsPromptWrote() {
    val written = AssemblyWrites(listOf(VariableChange.Increment(VariableScope.Chat, "turns")))

    assertEquals(written, GenerationEnd.Completed(written).writes)
    assertEquals(AssemblyWrites.None, GenerationEnd.Failed(ReplyFailure.GlorianaProblem, logId = null).writes)
    UnfinishedWhy.entries.forEach { why -> assertEquals(AssemblyWrites.None, GenerationEnd.Unfinished(why).writes) }
  }
}
