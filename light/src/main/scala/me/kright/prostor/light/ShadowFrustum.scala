package me.kright.prostor.light

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{LineColor, Lines}

import scala.collection.immutable.ArraySeq

/** What a map of shadows is for, as the last list has it, to be told or shown: [[LightMaps.sunFrusta]] and the others. Made anew each time it is asked for.
 *
 * @param place   the lamp, or the middle
 * @param side    of the map, or of one of its faces, texels; 0: it is wanted and there is none, or nothing is drawn into it yet
 * @param corners eight; two are joined if their numbers differ in one bit, and the bit of 4 is along the light */
final case class ShadowFrustum(name: String, place: Pga3dPoint, side: Int, corners: ArraySeq[Pga3dPoint]) derives CanEqual {
  /** about [[place]] */
  def scaled(share: Double): ShadowFrustum = copy(corners = corners.map(corner => place + (corner - place) * share))

  /** its edges */
  def addTo(lines: Lines, color: LineColor, width: Double = 1): Unit = for (axis <- FastRange(3)) {
    for (i <- FastRange(corners.length)) {
      val other = i | 1 << axis
      if (other != i && corners(i) != corners(other)) lines.add(corners(i), corners(other), color, width)
    }
  }

  /** Four corners, one after another, of where it is cut at a height: the light of the sun goes through a square there. An edge along the light that ends before has its end in place. */
  def at(height: Double): ArraySeq[Pga3dPoint] = ShadowFrustum.around.map { i =>
    val (from, to) = (corners(i), corners(i | 4))
    val rise = to.y - from.y
    if (rise == 0) from else from + (to - from) * Math.clamp((height - from.y) / rise, 0.0, 1.0)
  }
}


private object ShadowFrustum {
  private val around = ArraySeq(0, 1, 3, 2)
}
