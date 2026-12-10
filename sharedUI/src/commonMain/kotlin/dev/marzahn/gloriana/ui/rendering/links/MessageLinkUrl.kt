package dev.marzahn.gloriana.ui.rendering.links

data class MessageLinkUrl(
  val raw: String,
  val schemePrefix: String,
  val userInfo: String,
  val host: String,
  val remainder: String,
) {
  companion object {
    private val AllowedSchemes = setOf("http", "https")
    private val AuthorityDelimiters = charArrayOf('/', '?', '#')
    private const val SCHEME_SEPARATOR = "://"

    fun parse(url: String?): MessageLinkUrl? {
      val trimmed = url?.trim().orEmpty()
      val schemeEnd = trimmed.indexOf(SCHEME_SEPARATOR)
      val scheme = if (schemeEnd > 0) trimmed.substring(0, schemeEnd).lowercase() else ""
      if (scheme !in AllowedSchemes) return null
      val authorityStart = schemeEnd + SCHEME_SEPARATOR.length
      val restStart = trimmed.indexOfAny(AuthorityDelimiters, startIndex = authorityStart)
      val authorityEnd = if (restStart == -1) trimmed.length else restStart
      val authority = trimmed.substring(authorityStart, authorityEnd)
      val atIndex = authority.lastIndexOf('@')
      val userInfo = if (atIndex >= 0) authority.substring(0, atIndex + 1) else ""
      val host = if (atIndex >= 0) authority.substring(atIndex + 1) else authority
      val hasForbiddenAuthorityChar = authority.any { it.isWhitespace() || it == '\\' }
      return if (host.isEmpty() || hasForbiddenAuthorityChar) {
        null
      } else {
        MessageLinkUrl(
          raw = trimmed,
          schemePrefix = trimmed.substring(0, authorityStart),
          userInfo = userInfo,
          host = host,
          remainder = if (restStart == -1) "" else trimmed.substring(restStart),
        )
      }
    }
  }
}
