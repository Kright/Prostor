package me.kright.prostor.nature.scatter

import me.kright.prostor.scene.{Scene, SceneModel}

import java.util.concurrent.Executor
import scala.collection.mutable.ArrayBuffer

/** The squares around the eye with the things of one size. They come before they are seen and go after it.
 *
 * @param size the class of [[Thinning]] */
private[nature] final class ScatterRing(layer: ScatterLayer, size: Int, modelCount: Int) {
  import ScatterRing.*

  private val reach = layer.end * Thinning.classes(size).reach
  private val cells = Math.max(Math.rint(reach / squares / layer.cells.spacing).toInt, 4)
  private val side = cells * layer.cells.spacing
  private val ahead = 0.6 * side
  /** along x, and along z: no two that are wanted share a place in [[all]] */
  private val across = Math.ceil(2 * (reach + ahead + slack * side) / side).toInt + 3
  private val all = new Array[ScatterSquare | Null](across * across)
  /** the nearest one last */
  private val wanted = ArrayBuffer.empty[ScatterSquare]
  private val making = ArrayBuffer.empty[ScatterSquare]
  private var planX, planZ = Double.PositiveInfinity

  def isReady: Boolean = wanted.isEmpty && making.isEmpty && planX < Double.PositiveInfinity

  def follow(scene: Scene, x: Double, z: Double): Unit = if (Math.max(Math.abs(x - planX), Math.abs(z - planZ)) > 0.25 * side) {
    planX = x
    planZ = z
    for (i <- all.indices) {
      val square = all(i)
      if (square != null && distance(square.column, square.row) > reach + ahead + slack * side) {
        square.leave(scene)
        all(i) = null
        wanted -= square
        making -= square
      }
    }
    val (firstColumn, lastColumn) = (Math.floor((x - reach - ahead) / side).toInt, Math.floor((x + reach + ahead) / side).toInt)
    for (row <- Math.floor((z - reach - ahead) / side).toInt to Math.floor((z + reach + ahead) / side).toInt; column <- firstColumn to lastColumn) {
      val place = Math.floorMod(row, across) * across + Math.floorMod(column, across)
      if (all(place) == null && distance(column, row) <= reach + ahead) {
        val square = new ScatterSquare(layer, column, row, cells, size, modelCount)
        all(place) = square
        wanted += square
      }
    }
    wanted.sortInPlaceBy(square => -distance(square.column, square.row))
  }

  /** @param most of squares at once
   *  @return how many are counted now */
  def begin(executor: Executor, most: Int): Int = {
    while (making.length < most && wanted.nonEmpty) {
      val square = wanted.remove(wanted.length - 1)
      making += square
      executor.execute(square)
    }
    making.length
  }

  /** @param room      for so many things in this frame; one square may have more
   *  @param isInOrder whether a square waits for those begun before it, so the scene is the same each time
   *  @return what is left of the room */
  def stand(scene: Scene, models: Array[SceneModel], room: Int, isInOrder: Boolean): Int = {
    var left = room
    var i = 0
    while (i < making.length && left > 0) {
      val square = making(i)
      if (square.isMade) {
        square.stand(scene, models)
        left -= square.count + perSquare
        making.remove(i)
      } else i = if (isInOrder) making.length else i + 1
    }
    left
  }

  def leave(scene: Scene): Unit = {
    for (i <- all.indices) {
      val square = all(i)
      if (square != null) square.leave(scene)
      all(i) = null
    }
    wanted.clear()
    making.clear()
  }

  /** from where the plan was made to the nearest place of a square, metres */
  private def distance(column: Int, row: Int): Double =
    Math.hypot(Math.max(0, Math.max(column * side - planX, planX - (column + 1) * side)), Math.max(0, Math.max(row * side - planZ, planZ - (row + 1) * side)))
}


private[nature] object ScatterRing {
  /** from the eye to the end */
  private inline val squares = 8
  /** sides of a square that it stays beyond where it came, so one at the border does not come and go */
  private inline val slack = 0.35
  /** what a square costs beside its things, by things */
  private inline val perSquare = 100
}
