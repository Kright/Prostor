package me.kright.prostor.scene

import me.kright.gametools.flatarray.{FlatMutableView, FlatView}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.caster.{CasterChanges, CasterMotion}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanListWatcher}

/** What has changed among the things that cast shadows, for one who keeps maps of them. Made by [[Scene.trackCasters]]; closed by who has
 * asked, by the thread that changes the scene and before the scene. Blended things cast none and are not told of, nor are the parameters of
 * a [[MaterialType]] of one's own. */
final class CasterTrack private[scene](motion: CasterMotion) extends VulkanListWatcher, AutoCloseable {
  // under the lock, but for the content of `told`
  private var waiting = new CasterChanges
  private var told = new CasterChanges
  /** of lists that are neither submitted nor given up, `told` among them */
  private val handedOut = new java.util.ArrayList[CasterChanges]()
  private val free = new java.util.ArrayList[CasterChanges]()
  waiting.isEverything = true

  /** between which all that casts stands */
  val heights: CasterHeights = new CasterHeights(motion)

  /** Between [[Scene.select]] of `list` and the next one: from here on this class tells what has changed since the last call, for the maps
   * that `list` draws. If the list is given up, the next call tells it again. */
  def take(list: VulkanCommandList): Unit = synchronized {
    if (told.givenTo == null) free.add(told)
    told = waiting
    told.givenTo = list
    if (!isWatched(list)) list.watch(this)
    handedOut.add(told)
    waiting = if (free.isEmpty) new CasterChanges else free.remove(free.size - 1).nn
    waiting.clear()
  }

  /** Too much to be told one by one, or the first call: all is to be drawn anew, and the rest here is empty. */
  def everything: Boolean = told.isEverything

  /** balls in which what stands still is another now */
  def still: FlatView[Pga3dSphere] = told.still

  /** What moves and has changed, and what has just come to rest. A thing begins to move at a change of its pose or of its live vertices, and
   * moves until [[Scene.framesToRest]] frames go by without one. What sways by a [[VertexMovement]] is here each frame. */
  def moving: FlatView[CasterMove] = told.moving

  /** the number of the object of `moving(i)`, the same while it is in the scene */
  def movingSlot(i: Int): Int = told.slots(i)

  /** All that moves now, changed or not, by numbers of objects: the first one from `slot` on, -1 if there is none. In the time of [[take]]. */
  def nextMoving(slot: Int): Int = motion.nextMoving(slot)

  /** around things, by numbers of objects: those of [[nextMoving]] */
  def balls: FlatView[Pga3dSphere] = motion.balls

  override def close(): Unit = motion.remove(this)

  /** see [[CasterChanges.addStill]] */
  private[scene] def addStill(balls: FlatMutableView[Pga3dSphere], index: Int): Unit = synchronized(waiting.addStill(balls, index))

  /** see [[CasterChanges.addStill]] */
  private[scene] def addMove(slot: Int, balls: FlatMutableView[Pga3dSphere], before: Int, after: Int): Unit = {
    synchronized(waiting.addMove(slot, balls, before, after))
  }

  override def submitted(list: VulkanCommandList): Unit = takeBack(list, isGivenUp = false)

  override def givenUp(list: VulkanCommandList): Unit = takeBack(list, isGivenUp = true)

  private def isWatched(list: VulkanCommandList): Boolean = {
    for (i <- FastRange(handedOut.size)) if (handedOut.get(i).givenTo eq list) return true
    false
  }

  private def takeBack(list: VulkanCommandList, isGivenUp: Boolean): Unit = synchronized {
    var i = handedOut.size - 1
    while (i >= 0) {
      val changes = handedOut.get(i)
      if (changes.givenTo eq list) {
        handedOut.remove(i)
        changes.givenTo = null
        if (isGivenUp) waiting.addAll(changes)
        if (changes ne told) free.add(changes)
      }
      i -= 1
    }
  }
}
