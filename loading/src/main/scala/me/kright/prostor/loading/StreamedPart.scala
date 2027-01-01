package me.kright.prostor.loading

import me.kright.prostor.model.ModelException
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.scene.SceneNode

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** A [[WorldPart]] in a [[WorldStreamer]], for the thread of the loop.
 *
 * @param rule  null for that of the world
 * @param owner null for one that the program has added: it hides, shows and closes the others itself */
final class StreamedPart private[loading](val part: WorldPart, private[loading] val things: ArraySeq[StreamedThing], val rule: StreamRule | Null, private[loading] val owner: CellOwner | Null, world: WorldStreamer) extends AutoCloseable {
  /** as [[things]]; null for one that does not stand */
  private[loading] val standing = new Array[SceneNode | Null](things.size)
  private[loading] val scales: ArraySeq[Double] = part.stands.map(_.scale)
  @volatile private var staysWhole = false
  private[loading] var onFailed: (ModelException => Unit) | Null = null
  @volatile private[loading] var isStanding = false
  /** of all its places; 0 of a thing that is not known yet. By the planner */
  private[loading] def objectCount: Long = things.indices.map { i =>
    val size = things(i).sizeAt(GrainStep.coarsest)
    if (size == null) 0L else size.objects.toLong * part.stands(i).places.size
  }.sum

  // of the planner alone, for one plan
  private[loading] var distance = 0.0
  private[loading] var isWanted = false

  /** All of it, whatever the distance: what an editor works on. */
  def isKept: Boolean = staysWhole

  def isKept_=(isKept: Boolean): Unit = {
    staysWhole = isKept
    world.touch()
  }

  /** whether it stands in the scene, be it coarse */
  def isThere: Boolean = isStanding

  /** One for each of its things that stands, each at all its places. Lamps and sounds hang on them, and go with them. Others after [[remake]]: the part is among `arrived` again. */
  def nodes: ArraySeq[SceneNode] = standing.iterator.collect { case node: SceneNode => node }.to(ArraySeq)

  /** those of [[nodes]] that are this file */
  def nodesOf(file: Path): ArraySeq[SceneNode] = nodesOf(world.readers.source(file))

  /** those of [[nodes]] that are of this source */
  def nodesOf(source: ModelSource): ArraySeq[SceneNode] = {
    def isIt(thing: StreamedThing): Boolean = {
      val its = thing.source
      its != null && its == source
    }

    things.indices.iterator.filter(i => isIt(things(i))).map(standing(_)).collect { case node: SceneNode => node }.to(ArraySeq)
  }

  /** metres in the world that a pixel may cover where it is the coarsest; infinite while nothing is there */
  def grain: Double = {
    var coarsest = 0.0
    for ((thing, i) <- things.iterator.zipWithIndex if thing.failure == null || thing.isShown) {
      coarsest = Math.max(coarsest, if (thing.isShown) GrainStep.grainOf(thing.shownStep) * scales(i) else Double.PositiveInfinity)
    }
    coarsest
  }

  /** why something of it is not there, or no finer */
  def failure: ModelException | Null = things.iterator.map(_.failure).find(_ != null).orNull

  /** `take` gets what of it cannot be read or made, in place of `WorldStreamer.onFailure`; of a file that several parts have the first of them is told. */
  def onFailure(take: ModelException => Unit): this.type = {
    onFailed = take
    this
  }

  /** Its models are made anew, and its files read anew if they have changed; what stands stays until then. A file that other parts have changes there too. */
  def remake(): Unit = {
    things.foreach { thing =>
      thing.failure = null
      thing.isStale = true
    }
    world.touch()
  }

  /** It leaves the world, and does not come back. */
  override def close(): Unit = world.remove(this)

  override def toString: String = part.toString
}


object StreamedPart {
  given CanEqual[StreamedPart, StreamedPart] = CanEqual.derived
}
