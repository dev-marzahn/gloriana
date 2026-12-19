package dev.marzahn.gloriana.detekt

import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtElement

internal fun Rule.report(element: KtElement, message: String) = report(Finding(Entity.from(element), message))
