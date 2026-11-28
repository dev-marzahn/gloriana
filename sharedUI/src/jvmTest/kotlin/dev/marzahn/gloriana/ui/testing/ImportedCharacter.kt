package dev.marzahn.gloriana.ui.testing

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.FileImportResult
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.assertIs
import kotlin.uuid.Uuid

suspend fun LiveLibrary.importedCharacter(name: String, alternateGreetings: List<String> = emptyList()): Uuid {
  val alternates = alternateGreetings.joinToString { "\"$it\"" }
  val data = """{"name": "$name", "first_mes": "Hello, {{user}}.", "alternate_greetings": [$alternates]}"""
  val card = """{"spec": "chara_card_v2", "spec_version": "2.0", "data": $data}"""
  val file = Files.createTempFile("card", ".json").apply { writeText(card) }
  val keepBoth = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy) }
  val result = koin.get<CharacterRepository>().import(listOf(DesktopPickedFile(file)), keepBoth).single()
  return assertIs<FileImportResult.Imported>(result).id
}
