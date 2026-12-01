package dev.marzahn.gloriana.logic.tokens

enum class CountKind { Exact, Estimate }

data class TokenCount(val tokens: Int, val kind: CountKind)

fun List<TokenCount>.summed(): TokenCount = TokenCount(
  tokens = sumOf { it.tokens },
  kind = if (any { it.kind == CountKind.Estimate }) CountKind.Estimate else CountKind.Exact,
)
