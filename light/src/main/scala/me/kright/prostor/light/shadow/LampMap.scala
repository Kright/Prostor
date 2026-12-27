package me.kright.prostor.light.shadow

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.ClipMatrix
import me.kright.prostor.view.GpuPlaces.{insideMetre, wholeMetres}
import me.kright.prostor.light.{LampVolume, ShadowFilter}

import scala.collection.immutable.ArraySeq

/** What a lamp shone at from one place: one face across the axis of a cone of up to 150 degrees or just over the window of a beam, or the six of a cube along
 * the axes of the world. It keeps the place it was drawn from, so a late shadow is that of another moment and not a torn one. */
private[light] final class LampMap {
  /** of a face, texels; 0 for no map */
  var side = 0
  val tiles: Array[ShadowTile] = ShadowTile.array(6)
  var faces = 0
  /** by face: what of its tile is not as it should be */
  val stale: Array[TileRectangle] = Array.fill(6)(new TileRectangle)

  private var x, y, z = 0.0
  /** where the depth ends, metres */
  private var far = 1.0
  private var near = 0.25
  /** of a face, over the distance from the lamp: a half of its width and of its height, and where its middle is, off the axis to the right and down */
  private var halfX, halfY = 1.0
  private var offX, offY = 0.0
  // of the one face; `down`, as `right`, is a direction in the world
  private var rightX, rightY, rightZ, downX, downY, downZ, aheadX, aheadY, aheadZ = 0.0

  private[light] inline def place: Pga3dPoint = Pga3dPoint(x, y, z)

  /** texels of a face for a unit of the tangent, to the right: at its edge there are some more, for the filter to read */
  def perX: Double = (side / 2 - ShadowFilter.tentReach) / halfX

  /** and down */
  def perY: Double = (side / 2 - ShadowFilter.tentReach) / halfY

  /** where the axis goes through a face, texels from its corner */
  def middleX: Double = side / 2 - offX * perX

  def middleY: Double = side / 2 - offY * perY

  inline def aim(lamp: LampVolume): Unit = {
    aim(lamp.place.x, lamp.place.y, lamp.place.z, lamp.reach, lamp.axis.x, lamp.axis.y, lamp.axis.z, LampMap.tangentOf(lamp.cosine))
    val window = lamp.window
    if (window.isThere) fit(window.toLeft.x, window.toLeft.y, window.toLeft.z, window.left, window.right, window.bottom, window.top)
  }

  /** to a window: its texels turn with the lamp */
  def fit(toLeftX: Double, toLeftY: Double, toLeftZ: Double, left: Double, right: Double, bottom: Double, top: Double): Unit = {
    halfX = (left + right) / 2
    halfY = (bottom + top) / 2
    offX = (right - left) / 2
    offY = (bottom - top) / 2
    turn(-toLeftX, -toLeftY, -toLeftZ)
  }

  def aim(x: Double, y: Double, z: Double, reach: Double, axisX: Double, axisY: Double, axisZ: Double, tangent: Double): Unit = {
    this.x = x
    this.y = y
    this.z = z
    far = reach
    near = LampMap.nearOf(reach)
    setSquare(tangent)
    aheadX = axisX
    aheadY = axisY
    aheadZ = axisZ
    // across the axis and the vertical one, or z for a lamp that shines up or down
    val isSteep = Math.abs(axisY) > 0.95
    val (upY, upZ) = if (isSteep) (0.0, 1.0) else (1.0, 0.0)
    val (acrossX, acrossY, acrossZ) = (upZ * axisY - upY * axisZ, -upZ * axisX, upY * axisX)
    val length = Math.sqrt(acrossX * acrossX + acrossY * acrossY + acrossZ * acrossZ)
    turn(acrossX / length, acrossY / length, acrossZ / length)
  }

  private def setSquare(tangent: Double): Unit = {
    halfX = tangent
    halfY = tangent
    offX = 0
    offY = 0
  }

  /** @param x of a unit vector across the axis */
  private def turn(x: Double, y: Double, z: Double): Unit = {
    rightX = x
    rightY = y
    rightZ = z
    downX = aheadY * rightZ - aheadZ * rightY
    downY = aheadZ * rightX - aheadX * rightZ
    downZ = aheadX * rightY - aheadY * rightX
  }

  /** at the ball around a box, which the lamp is not in, and no farther
   *
   * @param seen from the lamp, at 0
   * @param x    of the lamp */
  def aim(seen: FlatArray[BoxView], x: Double, y: Double, z: Double, reach: Double): Unit = {
    val box = seen(0)
    val (toX, toY, toZ) = (box.center.x - x, box.center.y - y, box.center.z - z)
    val square = toX * toX + toY * toY + toZ * toZ
    val radius = box.half.norm
    this.x = x
    this.y = y
    this.z = z
    far = Math.sqrt(square) + radius
    near = LampMap.nearOf(reach)
    setSquare(radius / Math.sqrt(square - radius * radius))
    aheadX = -box.towards.x
    aheadY = -box.towards.y
    aheadZ = -box.towards.z
    rightX = box.right.x
    rightY = box.right.y
    rightZ = box.right.z
    downX = box.down.x
    downY = box.down.y
    downZ = box.down.z
  }

  /** of a [[ShadowFrustum]] */
  def corners: ArraySeq[Pga3dPoint] = ArraySeq.tabulate(8) { i =>
    val (right, down, ahead) = (if ((i & 1) == 0) -1.0 else 1.0, if ((i & 2) == 0) -1.0 else 1.0, if ((i & 4) == 0) -1.0 else 1.0)
    if (faces > 1) place + Pga3dVector(right, down, ahead) * far
    else if (ahead < 0) place
    else {
      val across = Pga3dVector(rightX, rightY, rightZ) * (offX + right * halfX) + Pga3dVector(downX, downY, downZ) * (offY + down * halfY)
      place + (Pga3dVector(aheadX, aheadY, aheadZ) + across) * far
    }
  }

  def texels: Long = faces.toLong * side * side

  def forget(): Unit = for (i <- FastRange(faces)) forget(i)

  def forget(face: Int): Unit = {
    stale(face).clear()
    stale(face).add(0, 0, side, side)
  }

  def isStale: Boolean = staleTexels > 0

  def staleTexels: Long = {
    var sum = 0L
    for (face <- FastRange(faces)) sum += stale(face).texels
    sum
  }

  /** something in a ball has changed */
  def touch(centerX: Double, centerY: Double, centerZ: Double, radius: Double): Unit = {
    val (toX, toY, toZ) = (centerX - x, centerY - y, centerZ - z)
    if (faces == 1) {
      touchFace(0, toX * rightX + toY * rightY + toZ * rightZ, toX * downX + toY * downY + toZ * downZ, toX * aheadX + toY * aheadY + toZ * aheadZ, radius)
    } else {
      for (face <- FastRange(faces)) {
        val sign = if ((face & 1) == 0) 1.0 else -1.0
        (face >> 1) match {
          case 0 => touchFace(face, toY, sign * toZ, sign * toX, radius)
          case 1 => touchFace(face, toZ, sign * toX, sign * toY, radius)
          case _ => touchFace(face, toX, sign * toY, sign * toZ, radius)
        }
      }
    }
  }

  /** what takes the world to the stale part of a face, as [[ShadowDraws.add]] wants it; `lamp_shadow` finds the same texel */
  def writeClip(face: Int, into: ArrayView2dFlat[Double]): Unit = {
    val part = stale(face)
    val scaleX = 2 * perX / part.width
    val scaleY = 2 * perY / part.height
    val shiftX = (2 * middleX - part.left - part.right) / part.width
    val shiftY = (part.top + part.bottom - 2 * middleY) / part.height
    // depth is steep / distance less a constant: 1 at the near side, 0 at the far one
    val steep = near * far / (far - near)
    if (faces == 1) {
      ClipMatrix.writePerspective(into, rightX, rightY, rightZ, -downX, -downY, -downZ, aheadX, aheadY, aheadZ, x, y, z, scaleX, scaleY, shiftX, shiftY, steep, steep / far)
    } else {
      val sign = if ((face & 1) == 0) 1.0 else -1.0
      (face >> 1) match {
        case 0 => ClipMatrix.writePerspective(into, 0, 1, 0, 0, 0, -sign, sign, 0, 0, x, y, z, scaleX, scaleY, shiftX, shiftY, steep, steep / far)
        case 1 => ClipMatrix.writePerspective(into, 0, 0, 1, -sign, 0, 0, 0, sign, 0, x, y, z, scaleX, scaleY, shiftX, shiftY, steep, steep / far)
        case _ => ClipMatrix.writePerspective(into, 1, 0, 0, 0, -sign, 0, 0, 0, sign, x, y, z, scaleX, scaleY, shiftX, shiftY, steep, steep / far)
      }
    }
  }

  /** @param pageOf  tiles, the number of its texture
   *  @param before  the row of the map that this one takes the place of, -1 for none
   *  @param share   of that one */
  inline def kept(inline textureOf: ShadowTile => Int, before: Int, share: Double, state: Int, boxes: Int): KeptMapRow = {
    KeptMapRow(metres = place.wholeMetres, inside = place.insideMetre, row = row(from = Pga3dVector.zero, textureOf, before, share, state, boxes, box = -1))
  }

  /** @param from  its place from the origin of the frame
   *  @param boxes see [[LampMapRow]], as `box` */
  inline def row(from: Pga3dVector, inline textureOf: ShadowTile => Int, before: Int, share: Double, state: Int, boxes: Int = -1, box: Int = -1): LampMapRow = LampMapRow(
    from = from,
    near = near.toFloat,
    right = Pga3dVector(rightX, rightY, rightZ),
    far = far.toFloat,
    down = Pga3dVector(downX, downY, downZ),
    texelsX = perX.toFloat,
    faces = state,
    before = before,
    share = share.toFloat,
    tile0 = tileOf(0, textureOf),
    tile1 = tileOf(1, textureOf),
    tile2 = tileOf(2, textureOf),
    tile3 = tileOf(3, textureOf),
    tile4 = tileOf(4, textureOf),
    tile5 = tileOf(5, textureOf),
    boxes = boxes,
    box = box,
    texelsY = perY.toFloat,
    middleX = middleX.toFloat,
    middleY = middleY.toFloat)

  private[light] inline def tileOf(face: Int, inline textureOf: ShadowTile => Int): Int = {
    if (face < faces) LampMapRow.tile(tiles(face), textureOf(tiles(face))) else 0
  }

  /** @param right down and ahead: the middle of the ball from the lamp, by the axes of the face */
  private def touchFace(face: Int, right: Double, down: Double, ahead: Double, radius: Double): Unit = if (ahead > -radius && ahead < far + radius) {
    stale(face).add(
      left = Math.max(Math.floor(middleX + perX * LampMap.sideOf(right, ahead, -radius)) - 1, 0).toInt,
      top = Math.max(Math.floor(middleY + perY * LampMap.sideOf(down, ahead, -radius)) - 1, 0).toInt,
      right = Math.min(Math.ceil(middleX + perX * LampMap.sideOf(right, ahead, radius)) + 1, side).toInt,
      bottom = Math.min(Math.ceil(middleY + perY * LampMap.sideOf(down, ahead, radius)) + 1, side).toInt)
  }
}


private[light] object LampMap {
  /** the cosine of 75 degrees: a wider cone has six faces */
  private inline val narrowest = 0.2588

  /** the tangent, along one axis, of the way to the side of a ball, which is not behind
   *
   * @param radius negative for the other side */
  private def sideOf(across: Double, ahead: Double, radius: Double): Double = {
    val square = across * across + ahead * ahead - radius * radius
    if (square <= 0) return radius * Double.PositiveInfinity

    val way = Math.sqrt(square)
    val cosine = ahead * way - radius * across
    if (cosine <= 0) radius * Double.PositiveInfinity else (across * way + radius * ahead) / cosine
  }

  /** where the depth begins, metres */
  private def nearOf(reach: Double): Double = Math.min(Math.max(reach / 120, 0.25), reach / 2)

  def facesOf(cosine: Double): Int = if (cosine >= narrowest) 1 else 6

  def tangentOf(cosine: Double): Double = if (facesOf(cosine) == 1) Math.max(Math.sqrt(1 - cosine * cosine) / cosine, 1e-3) else 1
}
