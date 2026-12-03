package dev.marzahn.gloriana.logic.variables

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

class VariableSession(private val start: Variables) {
  private val log = mutableListOf<VariableChange>()
  private val chat = ScopedVariables(VariableScope.Chat, start.chat, log)
  private val global = ScopedVariables(VariableScope.Global, start.global, log)

  internal operator fun get(scope: VariableScope): ScopedVariables = when (scope) {
    VariableScope.Chat -> chat
    VariableScope.Global -> global
  }

  internal fun current(): Variables = Variables(chat.values.toMap(), global.values.toMap())

  internal fun checkpoint(): Checkpoint = Checkpoint(current(), log.size)

  internal fun restore(checkpoint: Checkpoint) {
    chat.values.replaceWith(checkpoint.variables.chat)
    global.values.replaceWith(checkpoint.variables.global)
    log.subList(checkpoint.changeCount, log.size).clear()
  }

  fun changes(): List<VariableChange> = log.toList()

  internal fun writes(): VariableWrites =
    VariableWrites(chat = chat.values.changedFrom(start.chat), global = global.values.changedFrom(start.global))

  internal class Checkpoint(val variables: Variables, val changeCount: Int)
}

internal fun List<VariableChange>.appliedTo(stored: Variables): VariableWrites =
  VariableSession(stored).also { session -> forEach { change -> session[change.scope].applied(change) } }.writes()

private fun MutableMap<String, String>.replaceWith(values: Map<String, String>) {
  clear()
  putAll(values)
}

private fun Map<String, String>.changedFrom(start: Map<String, String>): Map<String, VariableWrite> =
  filter { (name, value) -> start[name] != value }.mapValues { (_, value) -> VariableWrite.Set(value) } +
    (start.keys - keys).associateWith { VariableWrite.Removed }

private sealed interface JavaScriptValue {
  val written: String
  val number: Double

  data class Text(override val written: String) : JavaScriptValue {
    override val number: Double get() = javaScriptNumber(written)
  }

  data class Number(override val number: Double) : JavaScriptValue {
    override val written: String get() = number.writtenAsJavaScript()
  }
}

private val JavaScriptValue.isFalsy: Boolean
  get() = written.isEmpty() || this is JavaScriptValue.Number && number == 0.0

internal class ScopedVariables(
  private val scope: VariableScope,
  start: Map<String, String>,
  private val log: MutableList<VariableChange>,
) {
  val values: MutableMap<String, String> = start.toMutableMap()

  fun read(name: String): String = valueOf(name).written

  fun set(name: String, value: String): Boolean = applied(VariableChange.Set(scope, name, value)) != null

  fun add(name: String, value: String): String? = applied(VariableChange.Add(scope, name, value))

  fun increment(name: String): String? = applied(VariableChange.Increment(scope, name))

  fun decrement(name: String): String? = applied(VariableChange.Decrement(scope, name))

  fun applied(change: VariableChange): String? {
    if (change.name.isEmpty()) return null
    log += change
    return when (change) {
      is VariableChange.Set -> "".also { values[change.name] = change.value }
      is VariableChange.Add -> added(change.name, JavaScriptValue.Text(change.value))
      is VariableChange.Increment -> added(change.name, JavaScriptValue.Number(1.0))
      is VariableChange.Decrement -> added(change.name, JavaScriptValue.Number(-1.0))
      is VariableChange.Remove -> "".also { values.remove(change.name) }
    }
  }

  private fun valueOf(name: String): JavaScriptValue {
    val stored = values[name] ?: return JavaScriptValue.Text("")
    val number = javaScriptNumber(stored)
    val text = stored.trimmedAsJavaScript().isEmpty() || number.isNaN()
    return if (text) JavaScriptValue.Text(stored) else JavaScriptValue.Number(number)
  }

  private fun added(name: String, amount: JavaScriptValue): String =
    valueOf(name).plus(amount)?.also { values[name] = it }.orEmpty()
}

private fun JavaScriptValue.plus(amount: JavaScriptValue): String? {
  val current = takeUnless { it.isFalsy } ?: JavaScriptValue.Number(0.0)
  val list = (current as? JavaScriptValue.Text)?.let { javaScriptArrayOrNull(it.written) }
  val sum = current.number + amount.number
  return when {
    list != null -> JsonArray(list + amount.json()).stringifiedAsJavaScript()
    amount.number.isNaN() || current.number.isNaN() -> current.writtenUnlessFalsy() + amount.written
    sum.isNaN() -> null
    else -> sum.writtenAsJavaScript()
  }
}

private fun JavaScriptValue.writtenUnlessFalsy(): String = if (isFalsy) "" else written

private fun JavaScriptValue.json(): JsonPrimitive = when (this) {
  is JavaScriptValue.Text -> JsonPrimitive(written)
  is JavaScriptValue.Number -> JsonPrimitive(number)
}
