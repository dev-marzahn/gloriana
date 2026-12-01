package dev.marzahn.gloriana.logic.tokens

enum class CountKind { Exact, Estimate }

data class TokenCount(val tokens: Int, val kind: CountKind)
