package dev.marzahn.gloriana.stubhost

import io.ktor.http.HttpMethod

private const val VERSION = "/v1/"
private const val JANITOR_PREFIX = "/janitor/"
private val JANITOR_ROOT_EXACT = setOf("/login", "/home", "/generateAlpha")
private val JANITOR_ROOT_PREFIXES = listOf("/hampter/", "/bot-avatars/")

internal data class PathAroundMode(val beforeMode: String, val formatPath: String) {
  fun withMode(name: String): String = "$beforeMode/$name$VERSION$formatPath"
}

internal sealed interface Target {
  data class Model(val mode: Mode, val format: ApiFormat, val path: PathAroundMode) : Target

  data class NoModel(val format: ApiFormat) : Target

  data class ModelList(val mode: Mode, val path: PathAroundMode) : Target

  data class Janitor(val mode: JanitorStubMode, val subpath: String) : Target

  data object Nowhere : Target
}

internal class Endpoints(private val modes: Modes) {
  val howToCall: String =
    "Send POST [/<label>...]/<mode>$VERSION{${ApiFormat.all.joinToString("|") { it.path }}}, " +
      "or GET [/<label>...]/<mode>$VERSION$MODELS_PATH, " +
      "where <mode> is one of ${modes.names.joinToString(", ")}."

  fun resolve(method: HttpMethod, path: String): Target = resolveJanitor(path) ?: resolveModel(method, path)

  private fun resolveModel(method: HttpMethod, path: String): Target {
    if (VERSION !in path) return Target.Nowhere
    val base = path.substringBeforeLast(VERSION)
    val formatPath = path.substringAfterLast(VERSION)
    val mode = if (base.startsWith("/")) modes.named(base.substringAfterLast('/')) else null
    val around = PathAroundMode(base.substringBeforeLast('/'), formatPath)
    val format = ApiFormat.byPath[formatPath]
    return when {
      formatPath == MODELS_PATH && mode != null && method == HttpMethod.Get -> Target.ModelList(mode, around)
      format == null -> Target.Nowhere
      mode != null && method == HttpMethod.Post -> Target.Model(mode, format, around)
      else -> Target.NoModel(format)
    }
  }

  private fun resolveJanitor(path: String): Target.Janitor? {
    if (path.startsWith(JANITOR_PREFIX)) {
      val after = path.removePrefix(JANITOR_PREFIX)
      val segment = after.substringBefore('/')
      val subpath = if ('/' in after) "/${after.substringAfter('/')}" else "/"
      return JanitorStubMode.bySegment[segment]?.let { Target.Janitor(it, subpath) }
    }
    return if (path in JANITOR_ROOT_EXACT || JANITOR_ROOT_PREFIXES.any(path::startsWith)) {
      Target.Janitor(JanitorStubMode.Normal, path)
    } else {
      null
    }
  }
}
