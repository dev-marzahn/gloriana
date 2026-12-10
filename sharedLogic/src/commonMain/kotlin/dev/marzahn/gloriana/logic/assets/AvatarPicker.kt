package dev.marzahn.gloriana.logic.assets

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

sealed interface AvatarPick {
  data class Picked(val avatar: AssetHash) : AvatarPick

  data object CantBeOpened : AvatarPick

  data object NotAnImage : AvatarPick

  data object StorageFull : AvatarPick

  data object Failed : AvatarPick
}

internal fun interface AvatarFiles {
  fun store(file: PickedFile): AvatarPick
}

internal class AvatarPicker(
  private val avatars: AvatarFiles,
  private val assetLock: AssetWriteLock,
) {
  suspend fun pick(file: PickedFile): AvatarPick =
    failingAs({ if (it.isStorageFull()) AvatarPick.StorageFull else AvatarPick.Failed }) {
      assetLock.whileStoringFile { withContext(Dispatchers.IO) { avatars.store(file) } }
    }
}
