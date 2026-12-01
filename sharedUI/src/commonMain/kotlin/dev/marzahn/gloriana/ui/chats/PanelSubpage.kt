package dev.marzahn.gloriana.ui.chats

sealed interface PanelSubpage {
  val key: String

  data class Picking(val kind: PickerKind) : PanelSubpage {
    override val key: String get() = kind.name
  }

  data object Lorebooks : PanelSubpage {
    override val key = "lorebooks"
  }

  data object AttachingLorebook : PanelSubpage {
    override val key = "attachingLorebook"
  }

  companion object {
    fun of(key: String): PanelSubpage? = when (key) {
      Lorebooks.key -> Lorebooks
      AttachingLorebook.key -> AttachingLorebook
      else -> PickerKind.entries.firstOrNull { it.name == key }?.let(::Picking)
    }
  }
}
