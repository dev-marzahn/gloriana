package dev.marzahn.gloriana.ui.rendering.links

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.plainTextClip
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_open_in_new_20
import dev.marzahn.gloriana.ui.resources.link_prompt_body
import dev.marzahn.gloriana.ui.resources.link_prompt_copy
import dev.marzahn.gloriana.ui.resources.link_prompt_open
import dev.marzahn.gloriana.ui.resources.link_prompt_open_failed
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val UrlBoxMaxHeight = 200.dp
private val ErrorIconSize = 16.dp

val LocalMessageLinkTap = staticCompositionLocalOf<(String) -> Unit> {
  { error("No MessageLinkHost provided") }
}

@Composable
fun MessageLinkHost(
  onCopyLink: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val onLinkTap = rememberMessageLinkTapHandler(onCopyLink)
  CompositionLocalProvider(LocalMessageLinkTap provides onLinkTap, content = content)
}

@Composable
fun rememberMessageLinkTapHandler(onCopyLink: (() -> Unit)? = null): (String) -> Unit {
  var pending by remember { mutableStateOf<MessageLinkUrl?>(null) }
  var openFailed by remember { mutableStateOf(false) }
  val uriHandler = LocalUriHandler.current
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  val latestOnCopy by rememberUpdatedState(onCopyLink)

  pending?.let { link ->
    OpenLinkPrompt(
      link = link,
      openFailed = openFailed,
      onCopy = {
        pending = null
        openFailed = false
        scope.launch {
          clipboard.setClipEntry(plainTextClip(link.raw))
          latestOnCopy?.invoke()
        }
      },
      onOpen = {
        if (openExternalUri(uriHandler, link.raw)) {
          pending = null
          openFailed = false
        } else {
          openFailed = true
        }
      },
      onDismiss = {
        pending = null
        openFailed = false
      },
    )
  }

  return remember {
    { rawUrl ->
      MessageLinkUrl.parse(rawUrl)?.let { parsed ->
        openFailed = false
        pending = parsed
      }
    }
  }
}

@Composable
fun OpenLinkPrompt(
  link: MessageLinkUrl,
  onCopy: () -> Unit,
  onOpen: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  openFailed: Boolean = false,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val cancelFocus = remember { FocusRequester() }
  val stacked = GlorianaTheme.widthClass.sheetStyle == SheetStyle.BottomSheet

  GlorianaSheet(onDismiss, modifier) {
    Text(stringResource(Res.string.link_prompt_title), style = type.headlineSmall, color = colors.text)
    Text(
      stringResource(Res.string.link_prompt_body),
      Modifier.padding(top = spacing.s8),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    UrlBox(link, Modifier.padding(top = spacing.s16))
    if (openFailed) {
      OpenLinkFailedRow(Modifier.padding(top = spacing.s12))
    }
    val copy = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.link_prompt_copy),
        onCopy,
        buttonModifier,
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_content_copy_20,
      )
    }
    val cancel = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.cancel),
        onDismiss,
        buttonModifier.focusRequester(cancelFocus),
        kind = ButtonKind.Ghost,
      )
    }
    val open = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.link_prompt_open),
        onOpen,
        buttonModifier,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_open_in_new_20,
      )
    }
    SheetButtons(Modifier.padding(top = spacing.s24)) { buttonModifier ->
      if (stacked) {
        open(buttonModifier)
        copy(buttonModifier)
        cancel(buttonModifier)
      } else {
        copy(buttonModifier)
        cancel(buttonModifier)
        open(buttonModifier)
      }
    }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
  }
}

@Composable
private fun OpenLinkFailedRow(modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(Res.drawable.ic_error),
      contentDescription = null,
      modifier = Modifier.size(ErrorIconSize),
      tint = colors.dangerText,
    )
    Text(
      text = stringResource(Res.string.link_prompt_open_failed),
      style = GlorianaTheme.type.material.bodySmall,
      color = colors.dangerText,
    )
  }
}

@Composable
private fun UrlBox(link: MessageLinkUrl, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val styled = remember(link, colors.text, colors.textMuted) {
    buildAnnotatedString {
      val emphasis = SpanStyle(color = colors.text, fontWeight = FontWeight.SemiBold)
      val muted = SpanStyle(color = colors.textMuted)
      withStyle(emphasis) { append(link.schemePrefix) }
      if (link.userInfo.isNotEmpty()) {
        withStyle(muted) { append(link.userInfo) }
      }
      withStyle(emphasis) { append(link.host) }
      if (link.remainder.isNotEmpty()) {
        withStyle(muted) { append(link.remainder) }
      }
    }
  }
  Box(
    modifier
      .fillMaxWidth()
      .heightIn(max = UrlBoxMaxHeight)
      .clip(shapes.control)
      .background(colors.surface2)
      .border(1.dp, colors.borderSubtle, shapes.control)
      .verticalScroll(rememberScrollState())
      .padding(spacing.s12),
  ) {
    Text(
      text = styled,
      style = GlorianaTheme.type.material.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
  }
}
