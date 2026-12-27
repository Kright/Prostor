package me.kright.prostor.engine.camera

/** What of [[OrbitAxes]] the mouse takes: a ball at an end of an axis, the disc around them, a button.
 *
 * @param side of a ball, to which a click leads
 * @param hint for the tooltip */
enum OrbitGrip(val side: OrbitSide | Null, val hint: String) {
  case Right extends OrbitGrip(OrbitSide.Right, OrbitGrip.of(OrbitSide.Right))
  case Top extends OrbitGrip(OrbitSide.Top, OrbitGrip.of(OrbitSide.Top))
  case Front extends OrbitGrip(OrbitSide.Front, OrbitGrip.of(OrbitSide.Front))
  case Left extends OrbitGrip(OrbitSide.Left, OrbitGrip.of(OrbitSide.Left))
  case Bottom extends OrbitGrip(OrbitSide.Bottom, OrbitGrip.of(OrbitSide.Bottom))
  case Back extends OrbitGrip(OrbitSide.Back, OrbitGrip.of(OrbitSide.Back))
  case Around extends OrbitGrip(null, "drag to go round, or the middle button")
  case Zoom extends OrbitGrip(null, "drag to come nearer, or the wheel")
  case Aside extends OrbitGrip(null, "drag to go aside, or Shift and the middle button")
  case Perspective extends OrbitGrip(null, "with perspective or without: 5 of the numpad")
}


object OrbitGrip {
  /** with the null of [[OrbitAxes.under]] too */
  given CanEqual[OrbitGrip | Null, OrbitGrip | Null] = CanEqual.derived

  /** by the ordinals of [[OrbitSide]] */
  def at(side: OrbitSide): OrbitGrip = fromOrdinal(side.ordinal)

  private def of(side: OrbitSide): String = s"$side: ${side.key} of the numpad"
}
