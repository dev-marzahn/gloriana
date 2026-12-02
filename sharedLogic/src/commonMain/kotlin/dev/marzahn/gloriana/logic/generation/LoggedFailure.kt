package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.connection.Connection

class LoggedFailure(val failure: ReplyFailure, val connection: Connection, val hadText: Boolean)
