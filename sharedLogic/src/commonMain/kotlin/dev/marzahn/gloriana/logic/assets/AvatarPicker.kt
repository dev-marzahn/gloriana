package dev.marzahn.gloriana.logic.assets

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

sealed interface AvatarPick {
  data class Picked(val avatar: AssetHash) : AvatarPick

  sealed interface Failure : AvatarPick

  data object CantBeOpened : Failure

  data object NotAnImage : Failure

  data object StorageFull : Failure

  data object Failed : Failure
}

internal fun interface AvatarFiles {
  fun store(file: PickedFile): AvatarPick
}

internal class AvatarPicker(
  private val avatars: AvatarFiles,
  private val assetLock: AssetWriteLock,
  private val fileWrites: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun pick(file: PickedFile): AvatarPick =
    failingAs(AvatarPick.Failed, storageFull = AvatarPick.StorageFull) {
      assetLock.whileStoringFile { withContext(fileWrites) { avatars.store(file) } }
    }
}
