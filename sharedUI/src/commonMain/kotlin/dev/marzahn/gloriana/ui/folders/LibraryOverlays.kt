package dev.marzahn.gloriana.ui.folders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

class LibraryOverlays(tagsPickerOpen: MutableState<Boolean>) {
  var tagsPickerOpen by tagsPickerOpen
  var folderDialog by mutableStateOf<FolderDialog?>(null)
  val anyOpen: Boolean get() = tagsPickerOpen || folderDialog != null
}

@Composable
fun rememberLibraryOverlays(): LibraryOverlays {
  val tagsPickerOpen = rememberSaveable { mutableStateOf(false) }
  return remember { LibraryOverlays(tagsPickerOpen) }
}
