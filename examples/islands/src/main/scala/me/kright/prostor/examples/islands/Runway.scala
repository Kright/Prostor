package me.kright.prostor.examples.islands

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{HeightMap, Placement}
import me.kright.prostor.nature.Noise

/** A strip along +z turned by `yaw`, on land that is made level for it.
 *
 * @param middle of its surface */
final case class Runway(middle: Pga3dPoint, yaw: Double, length: Double, width: Double) {
  val frame: Placement = Placement.at(middle.x, middle.y, middle.z, yaw)

  /** the way one lands and takes off */
  def ahead: Pga3dVector = frame.pose.axisZ

  /** @param along from the middle
   *  @param aside to the right of the middle line */
  def point(along: Double, aside: Double, up: Double = 0): Pga3dPoint = frame(Pga3dPoint(-aside, up, along))

  /** @param yaw from that of the strip */
  def at(along: Double, aside: Double, yaw: Double = 0): Placement = frame * Placement.at(-aside, 0, along, yaw)

  def placeOf(point: Pga3dPoint): (along: Double, aside: Double) = {
    val inFrame = frame.pose.reverseSandwich(point)
    (along = inFrame.z, aside = -inFrame.x)
  }

  /** whether some of the strip may lie in a box, seen from above */
  def isOn(box: Pga3dAABB): Boolean = {
    val ofStrip = frame.around(Pga3dAABB(Pga3dPoint(-width / 2, 0, -length / 2), Pga3dPoint(width / 2, 0, length / 2)))
    ofStrip.min.x < box.max.x && ofStrip.max.x > box.min.x && ofStrip.min.z < box.max.z && ofStrip.max.z > box.min.z
  }

  /** metres from the land that is level: the strip, what is beside it and a hem all around */
  def distance(x: Double, z: Double): Double = {
    val place = placeOf(Pga3dPoint(x, middle.y, z))
    Math.hypot(Math.max(0, Math.abs(place.along) - length / 2 - Runway.hem), Math.max(0, Math.abs(place.aside - Runway.asideOfLevel) - Runway.halfOfLevel))
  }

  /** the same land with a level place on it, whose slopes end `Runway.slope` metres away */
  def levelled(wild: HeightMap): HeightMap = {
    val heights = ArrayView2dFlat[Double](wild.rows, wild.columns)
    for (row <- FastRange(wild.rows); column <- FastRange(wild.columns)) {
      val (x, z) = (wild.x + column * wild.cell, wild.z + row * wild.cell)
      val far = distance(x, z)
      val height = wild.heights(row, column)
      heights(row, column) = if (far >= Runway.slope) height else Noise.mix(middle.y, height, MathUtil.smoothStep(0, Runway.slope, far + 25 * Noise.value(x / 60, z / 60) * Math.min(1, far / 50)))
    }
    new HeightMap(wild.x, wild.z, wild.cell, heights)
  }
}


object Runway {
  private val hem = 60.0
  private val slope = 190.0
  /** hangars stand on the left, the sea is on the right */
  private val asideOfLevel = -35.0
  private val halfOfLevel = 85.0
}
