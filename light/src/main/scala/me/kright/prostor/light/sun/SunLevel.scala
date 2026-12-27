package me.kright.prostor.light.sun

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.light.{ShadowFilter, ShadowFrustum, given}
import me.kright.prostor.scene.{ShadowImage, ViewKind}
import me.kright.prostor.vulkan.{VulkanCopyRectangles, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** One of the squares around the viewpoint: the map of what stands still, and what is shown where things move.
 *
 * @param texel      metres
 * @param showsMoves whether what moves is drawn over a copy of what stands; if not, all is drawn as if it stood */
private[light] final class SunLevel(val number: Int, val texel: Double, val showsMoves: Boolean, first: SunMap)(using VulkanDevice) extends AutoCloseable {
  /** taken in turns with the spare one */
  var map: SunMap = first
  /** how long the light has been another than that of [[map]], or the eye far along it */
  var framesOld = 0
  /** where the blocks of [[map]] have what stands and what moves */
  val shown: ShadowImage | Null = if (showsMoves) new ShadowImage(s"shadows/sun, level $number, shown", first.side) else null
  /** the blocks of [[shown]] that are as they should be */
  val fresh: BlockSet = new BlockSet(first.blocks)
  /** where something moves in this frame, so they are not */
  val changed: BlockSet = new BlockSet(first.blocks)

  /** where what moves is to be drawn */
  val rectangles: BlockRectangles = new BlockRectangles(first.blocks)
  /** of what stands, from the map to [[shown]] before that */
  val copies: VulkanCopyRectangles = new VulkanCopyRectangles
  private val copied = new BlockRectangles(first.blocks)
  val moving: BlockSet = new BlockSet(first.blocks)
  private val needed = new BlockSet(first.blocks)

  /** Blocks of the map, columns and rows counted from its seam: [[shown]] is read there, the ends are after the last ones. */
  var movingLeft, movingTop, movingRight, movingBottom = 0

  /** of [[map]] */
  def kind: ViewKind = if (showsMoves) ViewKind.StillShadow else ViewKind.Shadow

  /** the turn of the light, radians, that shifts by half a texel the shadow of a thing so many metres away from it */
  def step(way: Double): Double = 0.5 * texel / way

  /** texels of [[map]] from the eye to each side where a filter that reaches so far may stand */
  def reach(ofFilter: Int): Double = map.side * 0.5 - SunMap.blocksOff * BlockSet.texels - ofFilter

  /** the same along the light, in shares of its depth */
  def reachDeep(eye: Pga3dPoint): Double = 0.5 - Math.max(map.offMiddle(eye), 1.0 / SunMap.depthInWidths) - 0.01

  /** what of [[map]] is read around `eye` */
  private[light] def frustum(eye: Pga3dPoint, filter: ShadowFilter): ShadowFrustum = {
    val axes = map.axes
    val across = reach(filter.reach) * map.texel
    val along = reachDeep(eye) * map.range
    ShadowFrustum(s"the sun, level $number", eye, map.side, ArraySeq.tabulate(8) { i =>
      eye + axes.right * (if ((i & 1) == 0) -across else across) + axes.down * (if ((i & 2) == 0) -across else across) + axes.towards * (if ((i & 4) == 0) -along else along)
    })
  }

  /** another map, or the same one drawn anew: nothing of what is shown will do */
  def replaceMap(by: SunMap): Unit = {
    map = by
    framesOld = 0
    fresh.clear()
  }

  /** a thing that moves was or is there */
  def move(centerX: Double, centerY: Double, centerZ: Double, r: Double): Unit = {
    if (showsMoves) map.markBall(centerX, centerY, centerZ, r, changed) else map.move(centerX, centerY, centerZ, r)
  }

  def beginMoving(): Unit = {
    fresh.removeAll(changed)
    changed.clear()
    moving.clear()
    rectangles.clear()
    copies.clear()
  }

  /** A ball of what moves. Around it there are texels that the filter reads at a place, and those that it reads at the border of the place where moves are shown.
   *
   * @param reach of the filter */
  inline def addMoving(ball: Pga3dSphere, reach: Int): Unit = map.mark(ball, moving, margin = 2 * reach)

  /** finds [[rectangles]] and [[copies]], when all that moves is added */
  def planMoving(): Unit = {
    bound()
    needed.clear()
    FastRange.cfor(movingTop, _ < movingBottom, _ + 1) { i =>
      val row = (map.seamY + i) % map.blocks
      FastRange.cfor(movingLeft, _ < movingRight, _ + 1)(k => needed.add((map.seamX + k) % map.blocks, row))
    }
    needed.removeAll(fresh)
    if (needed.isEmpty) return

    fresh.addAll(needed)
    rectangles.cover(needed, map.seamX, map.seamY, most = 4)
    copied.cover(needed, map.seamX, map.seamY, most = Int.MaxValue)
    for (i <- FastRange(copied.size)) {
      val (x, y) = (copied.x(i) * BlockSet.texels, copied.y(i) * BlockSet.texels)
      copies.add(x, y, x, y, copied.width(i) * BlockSet.texels, copied.height(i) * BlockSet.texels)
    }
  }

  /** [[map]] is closed by who has made it */
  override def close(): Unit = if (shown != null) shown.close()

  private def bound(): Unit = {
    movingLeft = map.blocks
    movingTop = map.blocks
    movingRight = 0
    movingBottom = 0
    for (i <- FastRange(map.blocks)) {
      val row = moving.rows((map.seamY + i) % map.blocks)
      if (row != 0) {
        movingTop = Math.min(movingTop, i)
        movingBottom = i + 1
        for (k <- FastRange(map.blocks)) {
          if ((row >>> (map.seamX + k) % map.blocks & 1) != 0) {
            movingLeft = Math.min(movingLeft, k)
            movingRight = Math.max(movingRight, k + 1)
          }
        }
      }
    }
  }
}
