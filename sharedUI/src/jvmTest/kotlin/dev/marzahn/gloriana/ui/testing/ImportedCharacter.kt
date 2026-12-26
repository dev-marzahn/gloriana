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

fun cardFile(
  name: String,
  alternateGreetings: List<String> = emptyList(),
  creator: String = "",
  version: String = "",
  firstGreeting: String = "Hello, {{user}}.",
): DesktopPickedFile {
  val alternates = alternateGreetings.joinToString { "\"$it\"" }
  val data = """{"name": "$name", "first_mes": "$firstGreeting", "alternate_greetings": [$alternates], """ +
    """"creator": "$creator", "character_version": "$version"}"""
  val card = """{"spec": "chara_card_v2", "spec_version": "2.0", "data": $data}"""
  return DesktopPickedFile(Files.createTempFile("card", ".json").apply { writeText(card) })
}

suspend fun LiveLibrary.importedCharacter(name: String, alternateGreetings: List<String> = emptyList()): Uuid {
  val keepBoth = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy) }
  val result = koin.get<CharacterRepository>().import(listOf(cardFile(name, alternateGreetings)), keepBoth).single()
  return assertIs<FileImportResult.Imported>(result).id
}
