package dev.marzahn.gloriana.ui.rendering.web.document

internal enum class CspSource(val token: String) {
  None("'none'"),
  Inline("'unsafe-inline'"),
  AssetOrigin(WebDocument.ASSET_ORIGIN),
  Data("data:"),
  About("about:"),
}

internal data class ContentSecurityPolicy(
  val sandboxAllowsScripts: Boolean,
  val scriptSrc: CspSource,
  val frameSrc: CspSource,
  val childSrc: CspSource,
) {
  val header: Pair<String, String> get() = "Content-Security-Policy" to render()

  private fun render(): String = listOf(
    directive("default-src", CspSource.None),
    if (sandboxAllowsScripts) "sandbox allow-scripts" else "sandbox",
    directive("script-src", scriptSrc),
    directive("style-src", CspSource.Inline, CspSource.AssetOrigin),
    directive("img-src", CspSource.AssetOrigin, CspSource.Data),
    directive("font-src", CspSource.AssetOrigin),
    directive("media-src", CspSource.AssetOrigin),
    directive("connect-src", CspSource.None),
    directive("frame-src", frameSrc),
    directive("child-src", childSrc),
    directive("object-src", CspSource.None),
    directive("base-uri", CspSource.None),
    directive("form-action", CspSource.None),
  ).joinToString("; ")

  private fun directive(name: String, vararg sources: CspSource): String =
    "$name ${sources.joinToString(" ") { it.token }}"

  companion object {
    val Document: ContentSecurityPolicy = ContentSecurityPolicy(
      sandboxAllowsScripts = true,
      scriptSrc = CspSource.Inline,
      frameSrc = CspSource.None,
      childSrc = CspSource.None,
    )
  }
}
