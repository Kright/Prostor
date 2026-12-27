package me.kright.prostor.light.sun

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.light.given
import me.kright.prostor.light.shadow.SunAxes
import me.kright.prostor.scene.{ShadowImage, ViewKind}
import me.kright.prostor.view.ClipMatrix
import me.kright.prostor.vulkan.VulkanDevice

/** A square of texels across the light, moved by blocks: its image is a torus, so what stays is not drawn again. It knows which blocks are
 * to be drawn and where they are in the world.
 *
 * @param number of the map among those of its owner */
private[light] final class SunMap(val number: Int, val side: Int)(using VulkanDevice) extends AutoCloseable {
  val image: ShadowImage = new ShadowImage(s"shadows/sun $number", side)
  /** of its side */
  val blocks: Int = side / BlockSet.texels
  /** to be drawn before anybody reads them */
  val stale: BlockSet = new BlockSet(blocks)
  /** what [[takeStale]] has found; whoever draws them clears it before the next time */
  val rectangles: BlockRectangles = new BlockRectangles(blocks)

  /** where things have moved by less than half a texel */
  val waiting: BlockSet = new BlockSet(blocks)
  /** metres, by the fastest of them */
  private var moved = 0.0

  /** of what is drawn into it */
  private var itsKind = ViewKind.Shadow
  private var itsAxes: SunAxes | Null = null
  private var itsTexel = 0.0
  /** blocks */
  private var perMetre = 0.0
  /** in blocks from the zero of the world */
  private var firstX, firstY = 0L
  /** where the zero of the world is in its block, less than a texel */
  private var zeroX, zeroY = 0.0
  /** metres along the light where the depth is 0 */
  private var farthest = 0.0

  def isPlaced: Boolean = itsAxes != null

  def axes: SunAxes = itsAxes.nn

  def kind: ViewKind = itsKind

  /** metres */
  def texel: Double = itsTexel

  /** metres of the whole depth */
  def range: Double = SunMap.depthInWidths * side * itsTexel

  /** the column of the image and the row where the farthest blocks meet */
  def seamX: Int = wrapped(firstX)

  def seamY: Int = wrapped(firstY)

  /** Around `eye`; all of it is stale.
   *
   * @param before the map that it takes the place of, or this one: under another light its texels turn around the eye, so the edges near by do not go over to other texels.
   *               Null for a map that has nothing to do with any before it: its texels are the same whatever was drawn earlier */
  def place(axes: SunAxes, texel: Double, kind: ViewKind, eye: Pga3dPoint, before: SunMap | Null = null): Unit = {
    val isSame = before != null && (before.axes eq axes)
    // not as a pair: HotSpot does not compile what runs so seldom, and it would be an object
    val x = if (before == null) 0 else if (isSame) before.zeroX else before.blocksRight(eye)
    val y = if (before == null) 0 else if (isSame) before.zeroY else before.blocksDown(eye)
    itsAxes = axes
    itsTexel = texel
    perMetre = 1 / blockSize
    zeroX = 0
    zeroY = 0
    zeroX = if (before == null || isSame) x else SunMap.insideTexel(x - blocksRight(eye))
    zeroY = if (before == null || isSame) y else SunMap.insideTexel(y - blocksDown(eye))
    itsKind = kind
    firstX = Math.round(blocksRight(eye)) - blocks / 2
    firstY = Math.round(blocksDown(eye)) - blocks / 2
    farthest = along(axes.towards, eye) - range / 2
    forget()
  }

  /** all of it is to be drawn, where it is */
  def forget(): Unit = {
    stale.addAll()
    waiting.clear()
    moved = 0
  }

  /** Moves after the eye: what comes in is stale. */
  def follow(eye: Pga3dPoint): Unit = {
    val x = firstAround(blocksRight(eye), firstX)
    val y = firstAround(blocksDown(eye), firstY)
    // a block that goes out and the one that comes in are of one place of the image
    for (i <- FastRange(Math.min(Math.abs(x - firstX), blocks).toInt)) {
      val column = wrapped(Math.min(x, firstX) + i)
      for (row <- FastRange(blocks)) stale.add(column, row)
    }
    for (i <- FastRange(Math.min(Math.abs(y - firstY), blocks).toInt)) stale.rows(wrapped(Math.min(y, firstY) + i)) = BlockSet.ones(blocks)
    firstX = x
    firstY = y
  }

  /** 1 at the near side */
  def depthOf(place: Pga3dPoint): Double = (along(axes.towards, place) - farthest) / range

  /** how far the eye has gone along the light, in shares of the depth: at 0.5 it runs out */
  def offMiddle(eye: Pga3dPoint): Double = Math.abs(depthOf(eye) - 0.5)

  /** what stands there is another now */
  inline def touch(ball: Pga3dSphere): Unit = mark(ball, stale)

  /** A thing was or is there: its shadow is drawn anew once it is half a texel off, or that of another one, see [[moveBy]]. */
  def move(centerX: Double, centerY: Double, centerZ: Double, r: Double): Unit = markBall(centerX, centerY, centerZ, r, waiting)

  /** metres, by the fastest of what moves in this list */
  def moveBy(way: Double): Unit = moved += way

  /** The [[rectangles]] of blocks that are to be drawn now, in rows before `rowsEnd`; they are not stale any more. */
  def takeStale(rowsEnd: Int = blocks): Unit = {
    if (moved > itsTexel / 2) {
      stale.addAll(waiting)
      waiting.clear()
      moved = 0
    }
    rectangles.cover(stale, seamX, seamY, SunMap.mostRectangles, rowsEnd)
    for (row <- FastRange(rowsEnd)) stale.rows(row) = 0
  }

  /** adds the blocks where the shadow of a ball may be
   *
   * @param margin texels around it */
  inline def mark(ball: Pga3dSphere, into: BlockSet, margin: Int = 1): Unit = markBall(ball.center.x, ball.center.y, ball.center.z, ball.r, into, margin)

  /** see [[mark]]; a sphere given to a method that is not inlined would be an object for each thing in each frame */
  def markBall(centerX: Double, centerY: Double, centerZ: Double, r: Double, into: BlockSet, margin: Int = 1): Unit = {
    val reach = r * perMetre + margin.toDouble / BlockSet.texels
    val x = ClipMatrix.along(axes.right, centerX, centerY, centerZ) * perMetre + zeroX - firstX
    val y = ClipMatrix.along(axes.down, centerX, centerY, centerZ) * perMetre + zeroY - firstY
    val fromX = Math.max(Math.floor(x - reach), 0).toInt
    val fromY = Math.max(Math.floor(y - reach), 0).toInt
    val endX = Math.min(Math.floor(x + reach) + 1, blocks).toInt
    val endY = Math.min(Math.floor(y + reach) + 1, blocks).toInt
    if (fromX < endX) {
      val columns = BlockSet.wrapped(first = wrapped(firstX + fromX), count = endX - fromX, side = blocks)
      FastRange.cfor(fromY, _ < endY, _ + 1)(row => into.rows(wrapped(firstY + row)) |= columns)
    }
  }

  /** what takes the world to a rectangle of blocks of the image, as [[ShadowDraws.add]] wants it */
  def writeClip(rectangles: BlockRectangles, i: Int, into: ArrayView2dFlat[Double]): Unit = {
    val left = firstX + wrapped(rectangles.x(i) - firstX) - zeroX
    val top = firstY + wrapped(rectangles.y(i) - firstY) - zeroY
    val box = Pga3dAABB(
      Pga3dPoint(left * blockSize, -(top + rectangles.height(i)) * blockSize, farthest),
      Pga3dPoint((left + rectangles.width(i)) * blockSize, -top * blockSize, farthest + range))
    ClipMatrix.writeOrthographic(into, axes.right, up = -axes.down, axes.towards, box)
  }

  /** texels of the image from its left side, not wrapped: those of the map follow one another from [[seamX]] on */
  def columnOf(place: Pga3dPoint): Double = blocksRight(place) * BlockSet.texels - firstOfImage(firstX)

  def rowOf(place: Pga3dPoint): Double = blocksDown(place) * BlockSet.texels - firstOfImage(firstY)

  override def close(): Unit = image.close()

  /** texels before the image that has `first`, when images lie side by side */
  private def firstOfImage(first: Long): Double = Math.floorDiv(first, blocks).toDouble * side

  /** stays as long as the eye is within three quarters of a block from the middle */
  private def firstAround(eye: Double, first: Long): Long = {
    if (Math.abs(eye - (first + blocks / 2)) <= SunMap.blocksOff) first else Math.round(eye) - blocks / 2
  }

  /** a block of the world in the image; there are 2^n of them on a side */
  private def wrapped(block: Long): Int = (block & (blocks - 1)).toInt

  /** metres */
  private def blockSize: Double = BlockSet.texels * itsTexel

  private def blocksRight(place: Pga3dPoint): Double = along(axes.right, place) * perMetre + zeroX

  private def blocksDown(place: Pga3dPoint): Double = along(axes.down, place) * perMetre + zeroY

  private def along(axis: Pga3dVector, place: Pga3dPoint): Double = ClipMatrix.along(axis, place.x, place.y, place.z)
}


private[light] object SunMap {
  /** its depth: a step of 16 bits is a quarter of a texel of 2048 */
  inline val depthInWidths = 8
  /** how far the eye may be from the middle */
  inline val blocksOff = 0.75
  /** as many are drawn at once, by a view of culling each */
  private inline val mostRectangles = 16

  /** of so many blocks, what is left without whole texels */
  private def insideTexel(blocks: Double): Double = {
    val texels = blocks * BlockSet.texels
    (texels - Math.floor(texels)) / BlockSet.texels
  }
}
