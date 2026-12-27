package dev.marzahn.gloriana.ui.rendering.native

import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclaration

internal class CssProperty<S, T : Any>(
  private val read: (String) -> T?,
  private val initial: T? = null,
  private val inherit: T? = null,
  private val unset: T? = inherit,
  private val takesInherit: Boolean = true,
  private val set: S.(T?) -> S,
) {
  fun applyTo(styles: S, value: String): S? = when (value.lowercase()) {
    "inherit" -> if (takesInherit) styles.set(inherit) else null
    "initial" -> styles.set(initial)
    "unset" -> styles.set(unset)
    else -> read(value)?.let { styles.set(it) }
  }
}

internal typealias CssProperties<S> = Map<String, CssProperty<S, *>>

internal fun <S> CssProperties<S>.applyTo(styles: S, declaration: CssDeclaration): S? =
  this[declaration.property]?.applyTo(styles, declaration.value)
