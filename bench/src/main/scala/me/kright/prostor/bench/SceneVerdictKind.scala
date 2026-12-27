package me.kright.prostor.bench

/** in the order they are told
 *
 * @param said    of a scene
 * @param counted after a number of scenes */
enum SceneVerdictKind(val said: String, val counted: String) derives CanEqual {
  case Failed extends SceneVerdictKind("FAILED", "failed")
  case Unsteady extends SceneVerdictKind("NOT THE SAME TWICE: a bug of the engine or of the scene, whatever was changed", "not the same twice")
  case Changed extends SceneVerdictKind("CHANGED", "changed")
  case Counted extends SceneVerdictKind("the same picture, other numbers", "with other numbers")
  case New extends SceneVerdictKind("new", "new")
  case Same extends SceneVerdictKind("as it was", "as they were")
  /** by a tree that is to be compared with */
  case Kept extends SceneVerdictKind("drawn", "drawn")
}
