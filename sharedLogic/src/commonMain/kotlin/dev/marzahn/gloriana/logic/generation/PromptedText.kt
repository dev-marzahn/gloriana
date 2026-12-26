package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.summed

internal class CountedText(val text: String, val count: TokenCount) {
  fun sentAs(role: PromptRole): PromptSection = TextSection(role, text)

  fun loggedAs(role: PromptRole, origin: LogOrigin) = LoggedSection(origin, role, text, count, ejsErrors = emptyList())
}

internal class PromptedText(private val prompt: CountedText, private val input: CountedText) {
  val inputText: String get() = input.text
  val total: TokenCount = listOf(prompt.count, input.count).summed()
  val sections: List<PromptSection> = listOf(prompt.sentAs(PromptRole.System), input.sentAs(PromptRole.User))

  fun logged(promptOrigin: LogOrigin, inputOrigin: LogOrigin): List<LoggedSection> =
    listOf(prompt.loggedAs(PromptRole.System, promptOrigin), input.loggedAs(PromptRole.User, inputOrigin))
}
