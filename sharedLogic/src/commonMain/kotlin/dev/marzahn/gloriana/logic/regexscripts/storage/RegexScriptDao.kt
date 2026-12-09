package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val SCRIPTS_FOR_TARGET_QUERY =
  "SELECT s.* FROM $REGEX_SCRIPTS_TABLE s " +
    "INNER JOIN $REGEX_SCRIPT_LINKS_TABLE l ON l.scriptId = s.id " +
    "WHERE l.targetKind = :targetKind AND l.targetId = :targetId " +
    "ORDER BY s.position"

@Dao
@TypeConverters(RegexScriptConverters::class)
internal interface RegexScriptDao {
  @Query("SELECT * FROM $REGEX_SCRIPTS_TABLE ORDER BY position")
  fun observeAll(): Flow<List<RegexScriptEntity>>

  @Query("SELECT * FROM $REGEX_SCRIPTS_TABLE ORDER BY position")
  suspend fun all(): List<RegexScriptEntity>

  @Query("SELECT * FROM $REGEX_SCRIPTS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): RegexScriptEntity?

  @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM $REGEX_SCRIPTS_TABLE")
  suspend fun nextPosition(): Long

  @Upsert
  suspend fun upsert(script: RegexScriptEntity)

  @Query("UPDATE $REGEX_SCRIPTS_TABLE SET position = :position, updatedAt = :updatedAt WHERE id = :id")
  suspend fun place(id: Uuid, position: Long, updatedAt: Long)

  @Query("DELETE FROM $REGEX_SCRIPTS_TABLE WHERE id = :id")
  suspend fun delete(id: Uuid)

  @Query(SCRIPTS_FOR_TARGET_QUERY)
  fun observeForTarget(targetKind: RegexTargetKind, targetId: Uuid): Flow<List<RegexScriptEntity>>

  @Query(SCRIPTS_FOR_TARGET_QUERY)
  suspend fun forTarget(targetKind: RegexTargetKind, targetId: Uuid): List<RegexScriptEntity>

  @Query("SELECT * FROM $REGEX_SCRIPT_LINKS_TABLE WHERE scriptId = :scriptId")
  suspend fun linksOf(scriptId: Uuid): List<RegexScriptLinkEntity>

  @Query("SELECT * FROM $REGEX_SCRIPT_LINKS_TABLE WHERE targetKind = :targetKind AND targetId = :targetId")
  suspend fun linksTo(targetKind: RegexTargetKind, targetId: Uuid): List<RegexScriptLinkEntity>

  @Upsert
  suspend fun upsertLink(link: RegexScriptLinkEntity)

  @Query(
    "DELETE FROM $REGEX_SCRIPT_LINKS_TABLE WHERE scriptId = :scriptId AND targetKind = :targetKind " +
      "AND targetId = :targetId",
  )
  suspend fun deleteLink(scriptId: Uuid, targetKind: RegexTargetKind, targetId: Uuid)

  @Query("DELETE FROM $REGEX_SCRIPT_LINKS_TABLE WHERE scriptId = :scriptId")
  suspend fun deleteLinksOf(scriptId: Uuid)

  @Query("DELETE FROM $REGEX_SCRIPT_LINKS_TABLE WHERE targetKind = :targetKind AND targetId = :targetId")
  suspend fun deleteLinksTo(targetKind: RegexTargetKind, targetId: Uuid)

  @Query(
    "SELECT allowed FROM $REGEX_TARGET_CONSENT_TABLE WHERE targetKind = :targetKind AND targetId = :targetId",
  )
  fun observeTargetAllowed(targetKind: RegexTargetKind, targetId: Uuid): Flow<Boolean?>

  @Query(
    "SELECT allowed FROM $REGEX_TARGET_CONSENT_TABLE WHERE targetKind = :targetKind AND targetId = :targetId",
  )
  suspend fun isTargetAllowed(targetKind: RegexTargetKind, targetId: Uuid): Boolean?

  @Query("SELECT * FROM $REGEX_TARGET_CONSENT_TABLE WHERE targetKind = :targetKind AND targetId = :targetId")
  suspend fun findTargetConsent(targetKind: RegexTargetKind, targetId: Uuid): RegexTargetConsentEntity?

  @Upsert
  suspend fun upsertTargetConsent(consent: RegexTargetConsentEntity)

  @Query("DELETE FROM $REGEX_TARGET_CONSENT_TABLE WHERE targetKind = :targetKind AND targetId = :targetId")
  suspend fun deleteTargetConsent(targetKind: RegexTargetKind, targetId: Uuid)
}
