package dev.marzahn.gloriana.logic.storage

import androidx.room.Dao
import androidx.room.Query

@Dao
interface RemovalDao {
  @Query("SELECT COUNT(*) FROM removals")
  suspend fun count(): Int
}
