package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.GlorianaIconToggle
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.favourite
import dev.marzahn.gloriana.ui.resources.ic_favorite
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

const val FAVOURITE_ROW_MARK_TEST_TAG = "favourite-row-mark"

private val RowFavouriteIconSize = 16.dp

@Composable
internal fun FavouriteRowMark(isFavourite: Boolean, modifier: Modifier = Modifier) {
  if (!isFavourite) return
  Icon(
    painter = painterResource(Res.drawable.ic_favorite_filled),
    contentDescription = stringResource(Res.string.favourite),
    modifier = modifier.size(RowFavouriteIconSize).testTag(FAVOURITE_ROW_MARK_TEST_TAG),
    tint = GlorianaTheme.colors.textMuted,
  )
}

@Composable
internal fun FavouriteHeaderToggle(
  isFavourite: Boolean,
  announcement: String?,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier) {
    if (announcement != null) {
      Box(
        Modifier.semantics {
          liveRegion = LiveRegionMode.Polite
          contentDescription = announcement
        },
      )
    }
    GlorianaIconToggle(
      icon = painterResource(if (isFavourite) Res.drawable.ic_favorite_filled else Res.drawable.ic_favorite),
      contentDescription = stringResource(Res.string.favourite),
      checked = isFavourite,
      onCheckedChange = { onToggle() },
      tint = if (isFavourite) GlorianaTheme.colors.accentText else GlorianaTheme.colors.textMuted,
    )
  }
}
