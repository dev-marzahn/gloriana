package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open_character_page
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

private const val ANY_LINE = "\u0000"

fun opensCharacterPage(name: String): SemanticsMatcher {
  val (before, after) = runBlocking { getString(Res.string.open_character_page, name, ANY_LINE) }.split(ANY_LINE)
  val labelled = SemanticsMatcher("is labelled \"$before…$after\"") { node ->
    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { label ->
      label.length > before.length + after.length && label.startsWith(before) && label.endsWith(after)
    }
  }
  return labelled and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
}
