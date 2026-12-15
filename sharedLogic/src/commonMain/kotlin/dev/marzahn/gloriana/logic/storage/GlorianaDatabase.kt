package dev.marzahn.gloriana.logic.storage

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.marzahn.gloriana.logic.characters.storage.AddCharacters
import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetEntity
import dev.marzahn.gloriana.logic.characters.storage.CharacterChildDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterEntity
import dev.marzahn.gloriana.logic.characters.storage.CharacterFtsEntity
import dev.marzahn.gloriana.logic.characters.storage.CharacterGreetingEntity
import dev.marzahn.gloriana.logic.chat.storage.AddChats
import dev.marzahn.gloriana.logic.chat.storage.AddContinuedSwipe
import dev.marzahn.gloriana.logic.chat.storage.AddSupersededSwipes
import dev.marzahn.gloriana.logic.chat.storage.AddFailedLog
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovalDao
import dev.marzahn.gloriana.logic.chat.storage.ChatCharacterEntity
import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import dev.marzahn.gloriana.logic.chat.storage.ChatEntity
import dev.marzahn.gloriana.logic.chat.storage.ChatReferenceDao
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeDraftDao
import dev.marzahn.gloriana.logic.chat.storage.SwipeDraftEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.connection.storage.AddConnectionsAndLibrarySettings
import dev.marzahn.gloriana.logic.connection.storage.AddTokenFactor
import dev.marzahn.gloriana.logic.connection.storage.ConnectionDao
import dev.marzahn.gloriana.logic.connection.storage.ConnectionEntity
import dev.marzahn.gloriana.logic.connection.storage.ContextSizeFromHost
import dev.marzahn.gloriana.logic.folders.storage.FolderDao
import dev.marzahn.gloriana.logic.folders.storage.FolderEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookEntryEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookFtsEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookPlacesDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStateDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStateEntity
import dev.marzahn.gloriana.logic.personas.storage.AddPersonaAvatar
import dev.marzahn.gloriana.logic.personas.storage.AddPersonas
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import dev.marzahn.gloriana.logic.personas.storage.PersonaEntity
import dev.marzahn.gloriana.logic.personas.storage.PersonaFtsEntity
import dev.marzahn.gloriana.logic.presets.storage.AddPresets
import dev.marzahn.gloriana.logic.presets.storage.PresetDao
import dev.marzahn.gloriana.logic.presets.storage.PresetEntity
import dev.marzahn.gloriana.logic.presets.storage.PresetEntryEntity
import dev.marzahn.gloriana.logic.presets.storage.PresetGroupEntity
import dev.marzahn.gloriana.logic.regexscripts.storage.AddRegexTargetConsent
import dev.marzahn.gloriana.logic.regexscripts.storage.ChatRegexSetEntity
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptEntity
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetDao
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetEntity
import dev.marzahn.gloriana.logic.regexscripts.storage.ReplaceRegexScriptsWithSets
import dev.marzahn.gloriana.logic.rendering.storage.ChatBlockStateEntity
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowedEntity
import dev.marzahn.gloriana.logic.rendering.storage.ChatTierOverrideEntity
import dev.marzahn.gloriana.logic.rendering.storage.MessageTierOverrideEntity
import dev.marzahn.gloriana.logic.rendering.storage.RenderingStorageDao
import dev.marzahn.gloriana.logic.search.storage.SearchDao
import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingDao
import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.summary.storage.SnippetDao
import dev.marzahn.gloriana.logic.summary.storage.SnippetEntity
import dev.marzahn.gloriana.logic.summary.storage.StoreSnippetStaleMark
import dev.marzahn.gloriana.logic.tags.storage.ItemTagEntity
import dev.marzahn.gloriana.logic.tags.storage.TagDao
import dev.marzahn.gloriana.logic.tags.storage.TagEntity
import dev.marzahn.gloriana.logic.variables.storage.ChatVariableEntity
import dev.marzahn.gloriana.logic.variables.storage.GlobalVariableEntity
import dev.marzahn.gloriana.logic.variables.storage.VariableDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal const val DATABASE_FILE_NAME = "library.db"
internal const val DATABASE_VERSION = 21

@Database(
  entities = [
    TombstoneEntity::class,
    CharacterEntity::class,
    CharacterGreetingEntity::class,
    CharacterAssetEntity::class,
    ConnectionEntity::class,
    LibrarySettingEntity::class,
    PresetEntity::class,
    PresetEntryEntity::class,
    PresetGroupEntity::class,
    PersonaEntity::class,
    ChatEntity::class,
    ChatCharacterEntity::class,
    MessageEntity::class,
    SwipeEntity::class,
    SwipeDraftEntity::class,
    LorebookEntity::class,
    LorebookEntryEntity::class,
    LorebookAttachmentEntity::class,
    LorebookTimedStateEntity::class,
    ChatVariableEntity::class,
    GlobalVariableEntity::class,
    SnippetEntity::class,
    RegexSetEntity::class,
    RegexScriptEntity::class,
    ChatRegexSetEntity::class,
    MessageTierOverrideEntity::class,
    ChatTierOverrideEntity::class,
    ChatScriptsAllowedEntity::class,
    ChatBlockStateEntity::class,
    TagEntity::class,
    ItemTagEntity::class,
    FolderEntity::class,
    CharacterFtsEntity::class,
    PersonaFtsEntity::class,
    LorebookFtsEntity::class,
  ],
  version = DATABASE_VERSION,
)
@TypeConverters(StorageConverters::class)
abstract class GlorianaDatabase : RoomDatabase() {
  internal abstract fun tombstoneDao(): TombstoneDao

  internal abstract fun characterDao(): CharacterDao

  internal abstract fun characterChildDao(): CharacterChildDao

  internal abstract fun connectionDao(): ConnectionDao

  internal abstract fun librarySettingDao(): LibrarySettingDao

  internal abstract fun presetDao(): PresetDao

  internal abstract fun personaDao(): PersonaDao

  internal abstract fun chatDao(): ChatDao

  internal abstract fun chatReferenceDao(): ChatReferenceDao

  internal abstract fun chatRemovalDao(): ChatRemovalDao

  internal abstract fun swipeDraftDao(): SwipeDraftDao

  internal abstract fun lorebookDao(): LorebookDao

  internal abstract fun lorebookAttachmentDao(): LorebookAttachmentDao

  internal abstract fun lorebookTimedStateDao(): LorebookTimedStateDao

  internal abstract fun lorebookPlacesDao(): LorebookPlacesDao

  internal abstract fun variableDao(): VariableDao

  internal abstract fun snippetDao(): SnippetDao

  internal abstract fun regexSetDao(): RegexSetDao

  internal abstract fun renderingStorageDao(): RenderingStorageDao

  internal abstract fun tagDao(): TagDao

  internal abstract fun folderDao(): FolderDao

  internal abstract fun searchDao(): SearchDao
}

internal fun GlorianaDatabase.libraryItemTables(): LibraryItemTables =
  libraryItemTables(characterDao(), personaDao(), lorebookDao(), presetDao())

internal val migrations: List<Migration> =
  listOf(
    AddCharacters,
    AddConnectionsAndLibrarySettings,
    AddPresets,
    AddPersonas,
    AddChats,
    AddUserOrder,
    ContextSizeFromHost,
    AddTokenFactor,
    AddContinuedSwipe,
    AddFailedLog,
    AddSupersededSwipes,
    AddLorebooksAndVariables,
    AddSnippets,
    StoreSnippetStaleMark,
    AddPersonaAvatar,
    AddAdvancedRendering,
    AddRegexTargetConsent,
    ReplaceRegexScriptsWithSets,
    AddTagsFoldersAndFavourites,
    AddSearchFts,
  )

internal fun RoomDatabase.Builder<GlorianaDatabase>.buildGlorianaDatabase(
  queries: CoroutineDispatcher = Dispatchers.IO,
  driver: SQLiteDriver = BundledSQLiteDriver(),
): GlorianaDatabase = withDriver(queries, driver).addMigrations(*migrations.toTypedArray()).build()

internal fun <T : RoomDatabase> RoomDatabase.Builder<T>.withDriver(
  queries: CoroutineDispatcher,
  driver: SQLiteDriver,
): RoomDatabase.Builder<T> =
  setDriver(driver)
    .setQueryCoroutineContext(queries)
    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
