package me.kright.prostor.inspector

/** One time a part of a frame is entered: a `scope` of a list, or passes in a row whose labels begin alike.
 *
 * @param path  of the labels through /, with the number of the time in it when it is not the first
 * @param group the path without numbers: what is folded together
 * @param isAlike it is no scope of a list */
final class FrameGraphScope private[inspector](val parent: FrameGraphScope | Null, val label: String, val path: String, val group: String,
                                               val isAlike: Boolean = false) {
  val depth: Int = if (parent == null) 0 else parent.depth + 1

  /** itself or one around it */
  def at(depth: Int): FrameGraphScope = if (depth == this.depth) this else parent.nn.at(depth)
}
