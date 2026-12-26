package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.storage.FixtureDatabase

suspend fun FixtureDatabase.chatTitles(): List<String> = chatDao().all().map { it.title }
