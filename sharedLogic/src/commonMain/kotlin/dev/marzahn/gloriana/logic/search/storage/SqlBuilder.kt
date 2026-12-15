package dev.marzahn.gloriana.logic.search.storage

import androidx.room.RoomRawQuery
import kotlin.uuid.Uuid

private sealed interface SqlArg {
  data class Text(val value: String) : SqlArg

  data class Blob(val value: ByteArray) : SqlArg

  data class Integer(val value: Long) : SqlArg
}

internal class SqlBuilder {
  private val sql = StringBuilder()
  private val args = mutableListOf<SqlArg>()

  fun append(chunk: String) {
    sql.append(chunk)
  }

  fun bindText(value: String) {
    args.add(SqlArg.Text(value))
  }

  fun bindUuid(value: Uuid) {
    args.add(SqlArg.Blob(value.toByteArray()))
  }

  fun bindLong(value: Long) {
    args.add(SqlArg.Integer(value))
  }

  fun build(): RoomRawQuery = RoomRawQuery(sql.toString()) { statement ->
    args.forEachIndexed { index, arg ->
      val position = index + 1
      when (arg) {
        is SqlArg.Text -> statement.bindText(position, arg.value)
        is SqlArg.Blob -> statement.bindBlob(position, arg.value)
        is SqlArg.Integer -> statement.bindLong(position, arg.value)
      }
    }
  }
}
