package me.kright.prostor.loading

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.WorldCell
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** Squares of one form that are made at once, by the loop: told beside it, then made by the streamer, then there. What comes is drawn by the scene till it is hidden.
 *
 * @param cells by rows, in each from the west */
private[loading] final class CellGroup(val level: Int, val key: Long, val cells: ArraySeq[WorldCell]) {
  /** null where nobody needs that one */
  val users: Array[CellSquare | Null] = Array.fill(cells.length)(null)
  var userCount = 0
  /** what is told of it is of use to nobody */
  @volatile var isDropped = false
  /** null once it was told */
  var telling: BackgroundWork[CellTold | Null] | Null = null
  /** for each of its squares; null before, and where the coarser form of the same side has them */
  var answers: ArraySeq[CellAnswer] | Null = null
  /** null before, and where there is nothing */
  var part: StreamedPart | Null = null
  /** what could not be made of it is left out, for all of it has failed once */
  var hasGaps = false
  /** each of its squares is there or has failed */
  var isOver = false
  /** of the scene */
  var need: SceneNeed = SceneNeed.zero

  val nodes: Array[ArraySeq[SceneNode]] = Array.fill(cells.length)(ArraySeq.empty)
  val isThere: Array[Boolean] = new Array(cells.length)
  val isFailed: Array[Boolean] = new Array(cells.length)
  /** to be drawn, and whether the scene does */
  val isSeen, isDrawn: Array[Boolean] = new Array[Boolean](cells.length)

  /** of [[users]] those that there are */
  def needed: ArraySeq[CellSquare] = ArraySeq.from(users.iterator.collect { case square: CellSquare => square })
}


private[loading] object CellGroup {
  given CanEqual[CellGroup | Null, Null] = CanEqual.derived
}


/** @param box     around all squares of a group
 * @param answers for each square, null where the coarser form of the same side has them
 * @param things  why not, if they could not be told; null for a model that tells by itself */
private[loading] final case class CellTold(box: Pga3dAABB, answers: ArraySeq[CellAnswer] | Null, things: ArraySeq[PartThing] | Exception | Null)


private[loading] object CellTold {
  given CanEqual[CellTold | Null, Null] = CanEqual.derived
}
