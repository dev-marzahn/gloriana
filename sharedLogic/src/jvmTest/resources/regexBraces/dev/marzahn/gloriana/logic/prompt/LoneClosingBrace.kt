package dev.marzahn.gloriana.logic.prompt

private val raw = Regex("""\{\{(char)}}""")
private val quoted = Regex("\\{name}")
private val quantifier = Regex("""[0-9a-f]{3,8}""")
private val escaped = Regex("\\{\\{user\\}\\}")
