package me.kright.prostor.engine.camera

/** A side from which an [[OrbitCamera]] looks along an axis of the world, with the names of Blender: the front is seen from +z, and up is y. The first three are at the ends of x, y and z, their opposites follow.
 *
 * @param key of the numpad */
enum OrbitSide(val key: String, val yaw: Double, val pitch: Double) derives CanEqual {
  case Right extends OrbitSide("3", yaw = Math.PI / 2, pitch = 0)
  case Top extends OrbitSide("7", yaw = Math.PI, pitch = -Math.PI / 2)
  case Front extends OrbitSide("1", yaw = Math.PI, pitch = 0)
  case Left extends OrbitSide("Ctrl+3", yaw = -Math.PI / 2, pitch = 0)
  case Bottom extends OrbitSide("Ctrl+7", yaw = Math.PI, pitch = Math.PI / 2)
  case Back extends OrbitSide("Ctrl+1", yaw = 0, pitch = 0)

  /** 0 for x, 1 for y, 2 for z */
  def axis: Int = ordinal % 3

  /** of its end of the axis: 1 or -1 */
  def sign: Int = if (ordinal < 3) 1 else -1

  def opposite: OrbitSide = OrbitSide.fromOrdinal((ordinal + 3) % 6)
}


object OrbitSide {
  given CanEqual[OrbitSide | Null, OrbitSide | Null] = CanEqual.derived

  /** null for a view along none of the axes; from above and from below however it is turned */
  def of(view: OrbitView): OrbitSide | Null = OrbitSide.values.find(side => (view.copy(yaw = side.yaw, pitch = side.pitch).forward - view.forward).norm < 1e-6).orNull
}
