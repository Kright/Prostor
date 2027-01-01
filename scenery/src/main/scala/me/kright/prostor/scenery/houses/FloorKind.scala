package me.kright.prostor.scenery.houses

/** What is at the foot of a wall.
 *
 * @param height of that storey, for 1 of the others */
enum FloorKind(val height: Double) derives CanEqual {
  /** a storey as the others: the wall stands on another house */
  case Upper extends FloorKind(1)
  case Doors extends FloorKind(1.12)
  case Shops extends FloorKind(1.35)
  /** windows alone */
  case Plain extends FloorKind(1.12)
}


object FloorKind {
  val glsl: String = values.map(_.height.toFloat).mkString(s"const float footHeight[${values.length}] = float[](", ", ", ");")
}
