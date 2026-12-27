package me.kright.prostor.light.shadow

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.light.ShadowFilter
import me.kright.prostor.view.ClipMatrix
import me.kright.prostor.vulkan.struct.GpuTexture

/** The map of the sun for a [[PreciseBox]].
 *
 * @param number of the box */
private[light] final class SunBoxMap(val number: Int) extends BoxMap {
  private val sight = new BoxSight
  /** the map is of no use, wherever the box is */
  private var isForgotten = true
  private var itsTile = ShadowTile(page = 0, level = 0, code = 0)
  private var ofTile = 0


  override def forget(): Unit = isForgotten = true

  def tile: ShadowTile = itsTile

  override def tileSide: Int = ofTile

  override def take(tile: ShadowTile): Unit = {
    itsTile = tile
    ofTile = tile.side
    forget()
  }

  override def give(): ShadowTile = {
    ofTile = 0
    itsTile
  }

  def turn(box: PreciseBox, towards: Pga3dVector): Unit = sight.turn(box.at, towards.x, towards.y, towards.z)

  /** whether the map is not that of now, by the box and the light alone */
  def isStale: Boolean = isForgotten || !sight.isPlaced || SunAxes.angle(sight.views(0).towards, sight.views(1).towards) * radius > texel / 2

  /** whether a ball is in the box or on the way from it to the light */
  def isReached(x: Double, y: Double, z: Double, r: Double): Boolean = {
    val view = sight.views(0)
    val (toX, toY, toZ) = (x - view.center.x, y - view.center.y, z - view.center.z)
    val along = toX * view.towards.x + toY * view.towards.y + toZ * view.towards.z
    val reach = radius + r
    along > -reach && toX * toX + toY * toY + toZ * toZ - along * along < reach * reach
  }

  /** the map is drawn in this list */
  def drawNow(): Unit = {
    sight.drawNow()
    isForgotten = false
  }

  /** what takes the world to the map, as [[ShadowDraws.add]] wants it */
  def writeClip(into: ArrayView2dFlat[Double]): Unit = {
    val view = sight.views(1)
    val x = ClipMatrix.along(view.right, view.center.x, view.center.y, view.center.z)
    val y = -ClipMatrix.along(view.down, view.center.x, view.center.y, view.center.z)
    val z = ClipMatrix.along(view.towards, view.center.x, view.center.y, view.center.z)
    val half = width / 2
    ClipMatrix.writeOrthographic(into, view.right, up = -view.down, view.towards, Pga3dAABB(Pga3dPoint(x - half, y - half, z - half), Pga3dPoint(x + half, y + half, z + half)))
  }

  /** @param image of the page of its tile */
  inline def row(origin: Pga3dPoint, image: GpuTexture): SunBoxRow = {
    val view = sight.views(1)
    val from = origin - view.center
    val perMetre = 1 / texel
    val middle = ofTile * 0.5
    SunBoxRow(
      x = PreciseBox.planeOf(view.x, 1, from, 0),
      y = PreciseBox.planeOf(view.y, 1, from, 0),
      z = PreciseBox.planeOf(view.z, 1, from, 0),
      column = PreciseBox.planeOf(view.right, perMetre, from, itsTile.x + middle),
      row = PreciseBox.planeOf(view.down, perMetre, from, itsTile.y + middle),
      depth = PreciseBox.planeOf(view.towards, 1 / width, from, 0.5),
      halfSize = view.half,
      width = 1f / ofTile,
      left = itsTile.x.toFloat, top = itsTile.y.toFloat, right = (itsTile.x + ofTile).toFloat, bottom = (itsTile.y + ofTile).toFloat,
      side = Math.max(ofTile, ShadowTile.pageSide).toFloat, map = image)
  }

  private def radius: Double = sight.views(0).half.norm

  private def texel: Double = 2 * radius / (ofTile - 2 * ShadowFilter.tentReach)

  /** metres; its depth is the same */
  private def width: Double = texel * ofTile
}
