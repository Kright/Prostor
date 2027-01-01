package me.kright.prostor.loading

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.WorldCell
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** A square of a [[CellWorld]] in one of its forms, for the thread of the loop: from when it is wanted until it is neither wanted nor needed in place of finer ones.
 *
 * @param above the coarser one that it is a part of; null for one of the coarsest */
final class CellSquare private[loading](val cell: WorldCell, private[loading] val level: Int, val above: CellSquare | Null, world: CellWorld) {
  private[loading] val root: CellSquare = if (above == null) this else above.root

  // told beside the loop
  /** null before that for one of the coarsest */
  private[loading] var box: Pga3dAABB | Null = null
  /** null before that */
  private[loading] var answer: CellAnswer | Null = null

  // of the last plan
  private[loading] var distance = Double.PositiveInfinity
  /** of one that waits to be begun: the less, the sooner. Its distance, and for each finer form as much more as the finest reaches: so around the eye the coarser go first, and the finest do not wait for what is far */
  private[loading] var urgency = 0.0
  /** of one of the coarsest: [[CellTree]] keeps it in a list of its own */
  private[loading] var isNear = false
  /** to be seen through [[finer]] */
  private[loading] var wantsFiner = false

  /** all of them, or none while none is wanted or there */
  private[loading] var finer: ArraySeq[CellSquare] = ArraySeq.empty
  /** the finer ones are seen in its place */
  private[loading] var isOpen = false
  /** null before it is begun; it is the one of this number there */
  private[loading] var group: CellGroup | Null = null
  private[loading] var number = 0

  def form: CellForm = world.formOf(level)

  /** all of it stands in the scene, seen or hidden; so does one with nothing in it */
  def isThere: Boolean = {
    val made = group
    made != null && made.isThere(number)
  }

  /** it is what is drawn at its place */
  def isSeen: Boolean = {
    val made = group
    made != null && made.isThere(number) && made.isSeen(number)
  }

  /** One for each of its things that stands, in the order in which they were told: lamps hang on them and go with them. One for all where squares are made together or kept in the cache. */
  def nodes: ArraySeq[SceneNode] = {
    val made = group
    if (made == null) ArraySeq.empty else made.nodes(number)
  }

  private[loading] def isFailed: Boolean = {
    val made = group
    made != null && made.isFailed(number)
  }

  /** nothing of its place would be a hole without it */
  private[loading] def covers: Boolean = isThere || (finer.nonEmpty && finer.forall(_.covers))

  override def toString: String = s"the square ${cell.ix} ${cell.iz} of $form"
}


object CellSquare {
  given CanEqual[CellSquare, CellSquare] = CanEqual.derived

  given CanEqual[CellSquare | Null, Null] = CanEqual.derived
}


/** What is told of a place before anything stands there.
 *
 * @param finer boxes of the squares of the next smaller side, null if there is none */
private[loading] final case class CellAnswer(box: Pga3dAABB, isDivided: Boolean, finer: ArraySeq[Pga3dAABB] | Null)


private[loading] object CellAnswer {
  given CanEqual[CellAnswer | Null, Null] = CanEqual.derived
}
