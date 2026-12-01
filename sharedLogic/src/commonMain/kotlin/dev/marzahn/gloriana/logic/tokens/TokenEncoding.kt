package dev.marzahn.gloriana.logic.tokens

enum class TokenEncoding { O200kBase, Cl100kBase }

private val families: Map<Regex, TokenEncoding> = mapOf(
  Regex("(chat)?gpt-4o(-.*)?") to TokenEncoding.O200kBase,
  Regex("gpt-4\\.1(-.*)?") to TokenEncoding.O200kBase,
  Regex("gpt-5(\\.\\d+)?(-.*)?") to TokenEncoding.O200kBase,
  Regex("o[1-9]\\d*(-.*)?") to TokenEncoding.O200kBase,
  Regex("gpt-4(-.*)?") to TokenEncoding.Cl100kBase,
  Regex("gpt-3\\.?5(-.*)?") to TokenEncoding.Cl100kBase,
)

fun encodingFor(model: String): TokenEncoding? {
  val name = model.trim().substringAfterLast('/').substringBefore(':').lowercase()
  return families.entries.firstOrNull { (family, _) -> family.matches(name) }?.value
}
