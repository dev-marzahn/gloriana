package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import dev.marzahn.gloriana.ui.components.DETAIL_HEADER_TAG

private val InDetailHeader = hasAnyAncestor(hasTestTag(DETAIL_HEADER_TAG))

fun SemanticsMatcher.inDetailHeader(): SemanticsMatcher = this and InDetailHeader

fun SemanticsMatcher.outsideDetailHeader(): SemanticsMatcher = this and !InDetailHeader
