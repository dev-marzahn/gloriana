package dev.marzahn.gloriana.ui.rendering.web.document

import com.fleeksoft.ksoup.nodes.DataNode
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import dev.marzahn.gloriana.logic.images.AllowedWebImages

private const val REMOTE_IMAGE_PATH_PREFIX = "/remote-images/"
private const val HTTPS_SCHEME = "https://"
private const val HTTP_SCHEME = "http://"
private const val PROTOCOL_RELATIVE = "//"

private enum class AttributeKind {
  Url,
  Srcset,
}

private data class ImageAttributeRule(
  val attribute: String,
  val kind: AttributeKind,
  val requiredType: String? = null,
)

private val SrcsetRule = ImageAttributeRule("srcset", AttributeKind.Srcset)
private val SvgHrefRules = listOf(
  ImageAttributeRule("href", AttributeKind.Url),
  ImageAttributeRule("xlink:href", AttributeKind.Url),
)
private val LegacyBackgroundRule = listOf(ImageAttributeRule("background", AttributeKind.Url))

private val ImageAttributeRules: Map<String, List<ImageAttributeRule>> = mapOf(
  "img" to listOf(ImageAttributeRule("src", AttributeKind.Url), SrcsetRule),
  "source" to listOf(SrcsetRule),
  "input" to listOf(ImageAttributeRule("src", AttributeKind.Url, requiredType = "image")),
  "video" to listOf(ImageAttributeRule("poster", AttributeKind.Url)),
  "table" to LegacyBackgroundRule,
  "thead" to LegacyBackgroundRule,
  "tbody" to LegacyBackgroundRule,
  "tfoot" to LegacyBackgroundRule,
  "tr" to LegacyBackgroundRule,
  "td" to LegacyBackgroundRule,
  "th" to LegacyBackgroundRule,
  "image" to SvgHrefRules,
  "feimage" to SvgHrefRules,
  "use" to SvgHrefRules,
)

internal fun rewriteRemoteImages(document: Document, assetOrigin: String): AllowedWebImages {
  val registry = RemoteImageRegistry(assetOrigin)
  document.getAllElements().forEach { element ->
    rewriteHtmlImageAttributes(element, registry)
    rewriteCssImageUrls(element, registry)
  }
  return registry.allowedImages()
}

private fun rewriteHtmlImageAttributes(element: Element, registry: RemoteImageRegistry) {
  ImageAttributeRules[element.normalName()].orEmpty().forEach { rule ->
    val matchesType = rule.requiredType == null ||
      element.attr("type").trim().equals(rule.requiredType, ignoreCase = true)
    if (matchesType) {
      when (rule.kind) {
        AttributeKind.Url -> rewriteUrlAttribute(element, rule.attribute, registry)
        AttributeKind.Srcset -> rewriteSrcsetAttribute(element, rule.attribute, registry)
      }
    }
  }
}

private fun rewriteCssImageUrls(element: Element, registry: RemoteImageRegistry) {
  if (element.normalName() == "style") {
    val css = element.data()
    val rewritten = rewriteCssUrls(css, skipAtRules = true, registry = registry)
    if (rewritten != css) {
      element.empty()
      element.appendChild(DataNode(rewritten))
    }
  }
  if (element.hasAttr("style")) {
    val style = element.attr("style")
    val rewritten = rewriteCssUrls(style, skipAtRules = false, registry = registry)
    if (rewritten != style) element.attr("style", rewritten)
  }
}

private fun rewriteUrlAttribute(element: Element, attribute: String, registry: RemoteImageRegistry) {
  if (!element.hasAttr(attribute)) return
  val rewritten = registry.register(element.attr(attribute)) ?: return
  element.attr(attribute, rewritten)
}

private fun rewriteSrcsetAttribute(element: Element, attribute: String, registry: RemoteImageRegistry) {
  if (!element.hasAttr(attribute)) return
  val raw = element.attr(attribute)
  val rewritten = rewriteSrcset(raw, registry)
  if (rewritten != raw) element.attr(attribute, rewritten)
}

private fun rewriteSrcset(srcset: String, registry: RemoteImageRegistry): String {
  val candidates = mutableListOf<String>()
  var index = skipSrcsetSeparators(srcset, 0)
  while (index < srcset.length) {
    val urlEnd = readTokenEnd(srcset, index)
    val token = srcset.substring(index, urlEnd)
    val (rawUrl, descriptor, nextIndex) = if (token.endsWith(",")) {
      SrcsetCandidate(token.trimEnd(','), "", urlEnd)
    } else {
      readSrcsetDescriptor(srcset, token, urlEnd)
    }
    val finalUrl = registry.register(rawUrl) ?: rawUrl
    candidates += if (descriptor.isEmpty()) finalUrl else "$finalUrl $descriptor"
    index = skipSrcsetSeparators(srcset, nextIndex)
  }
  return candidates.joinToString(", ")
}

private data class SrcsetCandidate(val url: String, val descriptor: String, val nextIndex: Int)

private fun skipSrcsetSeparators(srcset: String, start: Int): Int {
  var index = start
  while (index < srcset.length && (srcset[index].isAsciiWhitespace() || srcset[index] == ',')) index++
  return index
}

private fun readTokenEnd(srcset: String, start: Int): Int {
  var index = start
  while (index < srcset.length && !srcset[index].isAsciiWhitespace()) index++
  return index
}

private fun readSrcsetDescriptor(srcset: String, url: String, start: Int): SrcsetCandidate {
  var index = start
  var parenDepth = 0
  while (index < srcset.length) {
    val ch = srcset[index]
    if (ch == '(') {
      parenDepth++
    } else if (ch == ')' && parenDepth > 0) {
      parenDepth--
    } else if (ch == ',' && parenDepth == 0) {
      break
    }
    index++
  }
  val descriptor = srcset.substring(start, index).trim()
  val after = if (index < srcset.length && srcset[index] == ',') index + 1 else index
  return SrcsetCandidate(url = url, descriptor = descriptor, nextIndex = after)
}

internal fun Char.isAsciiWhitespace(): Boolean =
  this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000C'

internal class RemoteImageRegistry(private val assetOrigin: String) {
  private val assetOriginSlash = "$assetOrigin/"
  private val byRemote = LinkedHashMap<String, String>()

  fun register(raw: String): String? {
    val normalized = normalizeRemoteUrl(raw.trim())
    val isOwnOrigin = normalized != null && (
      normalized.equals(assetOrigin, ignoreCase = true) ||
        normalized.startsWith(assetOriginSlash, ignoreCase = true)
      )
    return if (normalized == null || isOwnOrigin) {
      null
    } else {
      byRemote.getOrPut(normalized) { "$assetOrigin$REMOTE_IMAGE_PATH_PREFIX${byRemote.size}" }
    }
  }

  private fun normalizeRemoteUrl(trimmed: String): String? = when {
    trimmed.startsWith(PROTOCOL_RELATIVE) -> "https:$trimmed"
    trimmed.startsWith(HTTPS_SCHEME, ignoreCase = true) -> trimmed
    trimmed.startsWith(HTTP_SCHEME, ignoreCase = true) -> trimmed
    else -> null
  }

  fun allowedImages(): AllowedWebImages =
    AllowedWebImages(byRemote.entries.associate { (remote, asset) -> asset to remote })
}
