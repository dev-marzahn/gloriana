package dev.marzahn.gloriana.logic.characters

enum class PronounForm(val cardKeyAndMacroName: String) {
  Subjective("sub"),
  Objective("obj"),
  Possessive("poss"),
  PossessivePronoun("poss_p"),
  Reflexive("ref"),
  ;

  fun valueIn(pronouns: Pronouns): String? = when (this) {
    Subjective -> pronouns.subject
    Objective -> pronouns.objective
    Possessive -> pronouns.possessive
    PossessivePronoun -> pronouns.possessivePronoun
    Reflexive -> pronouns.reflexive
  }

  fun setIn(pronouns: Pronouns, value: String?): Pronouns = when (this) {
    Subjective -> pronouns.copy(subject = value)
    Objective -> pronouns.copy(objective = value)
    Possessive -> pronouns.copy(possessive = value)
    PossessivePronoun -> pronouns.copy(possessivePronoun = value)
    Reflexive -> pronouns.copy(reflexive = value)
  }

  companion object {
    fun pronouns(valueOf: (PronounForm) -> String?): Pronouns =
      entries.fold(Pronouns.None) { pronouns, form -> form.setIn(pronouns, valueOf(form)) }
  }
}
