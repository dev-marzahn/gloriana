package dev.marzahn.gloriana.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.uuid.Uuid

private val UuidSaver = Saver<Uuid?, String>(save = { it?.toString() }, restore = Uuid::parse)

@Composable
fun rememberSavedUuid(): MutableState<Uuid?> = rememberSaveable(stateSaver = UuidSaver) { mutableStateOf(null) }
