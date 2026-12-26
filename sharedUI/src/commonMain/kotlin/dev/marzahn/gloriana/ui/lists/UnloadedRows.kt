package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.Skeleton
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

fun LazyListScope.loadingRows() {
  item(key = "loading") { Skeleton { RowSkeletons() } }
}

fun LazyListScope.couldNotLoadNote(
  headline: StringResource,
  detail: StringResource,
  density: ListDensity,
  onRetry: () -> Unit,
) {
  item(key = "error") {
    RetryNote(
      stringResource(headline),
      detail,
      modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
      onRetry = onRetry,
    )
  }
}
