package me.kright.prostor.importer

import me.kright.prostor.model.ModelException

/** Says of what the import refuses where in the model it is. */
private final class ImportRefusals(file: String) {
  def at[T](place: String)(action: => T): T =
    try {
      action
    } catch {
      case refusal: IllegalArgumentException =>
        val problem = String.valueOf(refusal.getMessage).nn.replace("requirement failed: ", "")
        throw ModelException(file, place, problem, refusal)
    }
}
