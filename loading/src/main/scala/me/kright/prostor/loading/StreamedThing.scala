package me.kright.prostor.loading

import me.kright.prostor.model.ModelException
import me.kright.prostor.importer.ModelSource

import scala.collection.mutable

/** A model of a [[WorldStreamer]], which stands in one part or in many. Changed by the loop, and read beside it by the [[WorldPlanner]]: what that has seen may be over by the
 * time its plan is followed.
 *
 * @param source null for one that the program makes each time
 * @param open   makes what is brought, on any thread */
private[loading] final class StreamedThing(val source: ModelSource | Null)(val open: () => StreamedModel) {
  val name: String = if (source == null) "a model of the program" else source.toString

  /** what was opened is of a file of the cache, which may be spoilt and is made anew when it is opened again */
  def isCached: Boolean = source != null

  /** those of the world that have it */
  @volatile var userCount = 0
  /** the parts that stand and have it */
  val standing = mutable.LinkedHashSet[StreamedPart]()
  @volatile var standingCount = 0
  /** nothing but squares of a [[CellWorld]] are made of it */
  var isOfCells = false
  /** null before it was opened */
  @volatile var held: StreamedModel | Null = null
  /** a [[GrainStep]] of what is drawn */
  @volatile var shownStep: Int = GrainStep.none
  /** what is prepared and not shown, and its step; another object than [[held]] is to take its place */
  var next: StreamedModel | Null = null
  var nextStep: Int = GrainStep.none
  /** from the beginning of a task to the [[show]] of what it has made */
  @volatile var isBusy = false
  /** what it brings while it [[isBusy]] */
  var comes: SceneSize = SceneSize.zero
  /** to be opened again, though something is there */
  @volatile var isStale = false
  /** nobody tries again before [[StreamedPart.remake]] */
  @volatile var failure: ModelException | Null = null

  /** How often the scene has had no room for [[refusedStep]], though the sum of bytes had: the holes of its geometry were too short. */
  @volatile private var refusals = 0
  @volatile private var refusedStep: Int = GrainStep.none
  @volatile private var givenUpStep: Int = GrainStep.none

  // of the planner alone, for one plan
  var wantedStep: Int = GrainStep.none
  var nearest: Double = Double.PositiveInfinity
  /** of the parts that stand and have it, those that are to go */
  var goingCount = 0
  private val sizes = mutable.HashMap[Int, StreamedSize | Null]()
  private var sizesOf: StreamedModel | Null = null

  /** by the loop: `wanted` was asked for when it was refused */
  def refuse(wanted: Int): Unit = {
    refusals = refusalsAt(wanted) + 1
    refusedStep = wanted
  }

  def refusalsAt(wanted: Int): Int = if (refusedStep == wanted) refusals else 0

  /** Nothing can be done for it at this step, and it is not tried again before another one is wanted. */
  def giveUp(wanted: Int): Unit = givenUpStep = wanted

  def isGivenUp(wanted: Int): Boolean = givenUpStep == wanted

  /** another try for all */
  def forgetRefusals(): Unit = {
    refusals = 0
    refusedStep = GrainStep.none
    givenUpStep = GrainStep.none
  }

  def isShown: Boolean = shownStep != GrainStep.none

  /** Nothing more is to come before it can stand. */
  def isReady: Boolean = isShown || failure != null

  /** Null while nobody knows. What was closed keeps what is known of it: else a file that turned out to be too large would be closed, count as nothing and be opened again. By the
   * planner. */
  def sizeAt(step: Int): StreamedSize | Null = {
    val of = held
    if (step == GrainStep.none) return null
    if (of == null) {
      sizesOf = null
      return if (sizes.isEmpty) null else sizes(sizes.keysIterator.minBy(known => Math.abs(known - step)))
    }
    if (of ne sizesOf) {
      sizesOf = of
      sizes.clear()
    }
    var size = sizes.getOrElse(step, null)
    if (size == null) {
      size = of.sizeAt(GrainStep.grainOf(step))
      sizes(step) = size
    }
    size
  }

  /** It is too far to matter; by the planner. */
  def forgetSizes(): Unit = if (held == null) {
    sizesOf = null
    sizes.clear()
  }

  /** whether another step would change what is drawn; by the planner */
  def differs(step: Int, other: Int): Boolean = step != other && {
    val (one, another) = (sizeAt(step), sizeAt(other))
    one != null && another != null && one != another
  }
}


private[loading] object StreamedThing {
  given CanEqual[StreamedThing, StreamedThing] = CanEqual.derived
}
