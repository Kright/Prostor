package me.kright.prostor.nature.grass

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LodLimits, MeshPart, Model, Node, Placement}
import me.kright.prostor.nature.ground.WindowLevel
import me.kright.prostor.nature.{GrassLook, GroundWindows}
import me.kright.prostor.scene.{NodeLod, ViewKind}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq

/** Squares of one mesh of grass that stand around the eye, where something can grow. The place of one among the placements follows from its number in the world, so it stays there while the eye is near. */
private[nature] final class GrassSquares(app: ProstorApp, windows: GroundWindows, val look: GrassLook, frame: GpuAddress[GrassFrame]) extends AutoCloseable {
  import GrassSquares.*

  /** in a row */
  private val across = 2 * Math.ceil(look.end / side).toInt + 1
  private val loaded: LoadedModel = app.build("grass", FlatArray.from(ArraySeq.fill(across * across)(hidden))) {
    Model(Node("grass", parts = ArraySeq(MeshPart(if (look.isCards) GrassCards(look.density) else GrassMesh(look.density), GrassMaterial.of(look.isCards), limits = LodLimits(most = 1)))))
  }
  private val shares = if (look.isCards) GrassCards.shares else GrassMesh.shares
  private val wide = if (look.isCards) GrassCards.wide else GrassThinning.wide
  private val columns, rows = Array.fill(across * across)(Int.MinValue)
  private val isShown = new Array[Boolean](across * across)
  private var eyeX, eyeZ = Double.NaN
  private var pixel = 0.0
  /** some squares wait for their ground */
  private var isWhole = false
  private var isStarted = false

  app.scene.show(loaded.root, isShown = false)

  /** whether all of it is there */
  def isReady: Boolean = isStarted && isWhole

  def follow(viewpoint: Viewpoint, pixelNow: Double): Unit = {
    val model = loaded.model
    if (model == null) return

    if (!isStarted) {
      isStarted = true
      // its shadow would be a noise of thin lines, and a ray does not see where it is moved to
      app.scene.seenIn(loaded.root, ViewKind.Display, ViewKind.Mirror)
      val parameters = model.parameters("grass", GrassMaterial.materialType)
      app.scene.change(parameters, parameters.value.copy(frame = frame))
      app.scene.show(loaded.root)
    }
    if (pixelNow != pixel) {
      pixel = pixelNow
      app.scene.lod(loaded.root, NodeLod(end = look.end, band = 0, distances = distancesAt(pixelNow)))
    }
    val eye = viewpoint.position
    if (!isWhole || !(Math.hypot(eye.x - eyeX, eye.z - eyeZ) < margin)) {
      eyeX = eye.x
      eyeZ = eye.z
      isWhole = true
      placeAround()
    }
  }

  private def distancesAt(pixel: Double): ArraySeq[Double] = {
    var least = 0.0
    shares.map { share =>
      least = Math.max(GrassThinning.distanceOf(share, wide, pixel), least + 0.1)
      least
    }
  }

  private def placeAround(): Unit = {
    val firstColumn = Math.floor(eyeX / side).toInt - across / 2
    val firstRow = Math.floor(eyeZ / side).toInt - across / 2
    var row = firstRow
    while (row < firstRow + across) {
      var column = firstColumn
      while (column < firstColumn + across) {
        follow(Math.floorMod(row, across) * across + Math.floorMod(column, across), column, row)
        column += 1
      }
      row += 1
    }
  }

  private def follow(slot: Int, column: Int, row: Int): Unit = {
    val x = Math.max(Math.abs((column + 0.5) * side - eyeX) - side / 2, 0)
    val z = Math.max(Math.abs((row + 0.5) * side - eyeZ) - side / 2, 0)
    val isNear = x * x + z * z < (look.end + margin) * (look.end + margin)
    if (!isNear) hide(slot)
    else if (columns(slot) != column || rows(slot) != row) {
      val level = levelAt(column, row)
      if (level < 0) {
        hide(slot)
        isWhole = false
      } else {
        columns(slot) = column
        rows(slot) = row
        stand(slot, column, row, level)
      }
    }
  }

  private def hide(slot: Int): Unit = {
    columns(slot) = Int.MinValue
    if (isShown(slot)) {
      isShown(slot) = false
      app.scene.move(loaded.root, slot, hidden)
    }
  }

  /** the finest window that has all of the square, -1 for none yet */
  private def levelAt(column: Int, row: Int): Int = {
    val farthest = Math.max(Math.abs((column + 0.5) * side - eyeX), Math.abs((row + 0.5) * side - eyeZ)) + side
    var level = 0
    // a texel of the one after these is wider than half of a square
    while (level <= coarsest && windows.reach(level) < farthest) level += 1
    if (level > coarsest) -1 else level
  }

  private def stand(slot: Int, column: Int, row: Int, level: Int): Unit = {
    val step = (side / 2 / WindowLevel.texelOf(level)).toInt
    var least = Float.PositiveInfinity
    var most = Float.NegativeInfinity
    var i = 0
    while (i < 9) {
      val height = windows.heightOf(level, step * (2 * column + i % 3), step * (2 * row + i / 3))
      least = Math.min(least, height)
      most = Math.max(most, height)
      i += 1
    }
    val x = (column + 0.5) * side
    val z = (row + 0.5) * side
    if (canGrow(x, z, least, most)) {
      val quarter = Math.floorMod(row * 7 + column * 13 + (row >> 2) * column, 4)
      isShown(slot) = true
      app.scene.move(loaded.root, slot, Placement.at(x, 0.5 * (least + most), z, yaw = quarter * Math.PI / 2))
    } else if (isShown(slot)) {
      isShown(slot) = false
      app.scene.move(loaded.root, slot, hidden)
    }
  }

  /** no blade of the shader is left out by this */
  private def canGrow(x: Double, z: Double, least: Float, most: Float): Boolean = {
    val land = windows.land
    if (most < land.water + land.limits.sandTo - 0.6 || least > land.limits.snowFrom) return false
    // as a wall over the whole square
    if (most - least > 2.5 * side) return false
    if (land.fromPlot(x, z, within = side) < -0.75 * side) return false
    val road = land.nearestRoad(x, z)
    road < 0 || land.roadLines(road).road.width < 2 * side || land.fromRoad(land.roadLines(road), x, z) > -0.75 * side
  }

  override def close(): Unit = loaded.close()
}


private[nature] object GrassSquares {
  /** metres */
  inline val side = 4.0
  /** metres that the eye may go before squares are looked at again */
  private inline val margin = 1.0
  /** the last window with a texel at the middle of the side of a square */
  private inline val coarsest = 3
  private val hidden = Placement.at(0, -20_000, 0, scale = 1e-5)
}
