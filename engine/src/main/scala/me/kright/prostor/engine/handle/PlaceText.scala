package me.kright.prostor.engine.handle

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.given

import java.util.Locale

/** A drag in words, as Blender has them over its picture: `D: 2.000 m along x`. */
private[engine] object PlaceText {
  /** @param moved from where it was
   *  @param typed null while the mouse leads */
  def of(drag: HandleDrag, moved: Pga3dVector, typed: String | Null): String = {
    val handle = drag.handle
    val degrees = Math.toDegrees(drag.amount)
    if (handle.isTimes) s"Scale: ${amount("%.3f", drag.amount, typed)}${if (handle.isStretch) along(drag, if (handle.isPlaneStretch) "without" else "along") else ""}"
    else if (handle.isPull) "Size: %.3f m%s, by %.3f".formatLocal(Locale.ROOT, HandleDrag.along(drag.size.nn, handle.axis) + drag.amount, along(drag, "along"), drag.amount)
    else if (handle == PlaceHandle.OpenCone) "Cone: %.1f° from edge to edge, by %.1f°".formatLocal(Locale.ROOT, 2 * Math.toDegrees(drag.cone.nn.angle + drag.amount), 2 * degrees)
    else if (handle.isRing) s"Rotation: ${amount("%.2f", degrees, typed)}°${along(drag, "around")}"
    else if (handle.isArrow) s"D: ${amount("%.3f", drag.amount, typed)} m${along(drag, "along")}"
    else "D: x %.3f  y %.3f  z %.3f m%s".formatLocal(Locale.ROOT, moved.x, moved.y, moved.z, along(drag, "without"))
  }

  private def amount(format: String, value: Double, typed: String | Null): String =
    if (typed == null) format.formatLocal(Locale.ROOT, value) else s"[$typed]"

  private def along(drag: HandleDrag, word: String): String = drag.along match {
    case HandleAxes.OfView => ""
    case HandleAxes.OfWorld => s" $word ${letter(drag)}"
    case HandleAxes.OfThing => s" $word ${letter(drag)} of the thing"
  }

  private def letter(drag: HandleDrag): Char = "xyz".charAt(drag.handle.axis)
}
