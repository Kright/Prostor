package me.kright.prostor.scene

/** What a list has drawn into one map of shadows, or into one piece of it.
 *
 * @param name     given by its [[ShadowMapOwner]]
 * @param kind     what stands still, what moves, or both
 * @param commands it needs
 * @param isWhole  false if some of them had no room and it is to be drawn once more */
final case class ShadowMapCounts(name: String, kind: ViewKind, objects: Int, commands: Int, triangles: Long, isWhole: Boolean) derives CanEqual {
  override def toString: String = {
    val casters = kind match {
      case ViewKind.StillShadow => ", what stands still"
      case ViewKind.MovingShadow => ", what moves"
      case _ => ""
    }
    s"$name$casters: ${CountText.of(objects, "object")}, ${CountText.of(commands, "draw")}, ${CountText.of(triangles, "triangle")}${if (isWhole) "" else ", and there was no room for more"}"
  }
}
