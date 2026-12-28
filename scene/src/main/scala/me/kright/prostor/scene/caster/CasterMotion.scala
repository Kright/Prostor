package me.kright.prostor.scene.caster

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.{CasterTrack, ScenePart, given}
import me.kright.prostor.scene.gpu.ObjectTable

import java.util.BitSet

/** Which of the things that cast shadows move, and what of them has changed, for all tracks there are; without one it does nothing. What
 * happens is marked by slot and told once a [[tell]]. By the thread that changes the scene. */
private[scene] final class CasterMotion(val objects: ObjectTable) {
  private val tracks = new java.util.ArrayList[CasterTrack]()
  /** see [[Scene.framesToRest]] */
  var framesToRest = 60
  private var lastFrame = 0

  // by slot
  private var isCasting = new BitSet
  private var moving = new BitSet
  private var movedIn = new Array[Int](0)
  /** as the tracks know them, and one more at the end: the one that is being told */
  var balls: FlatArray[Pga3dSphere] = FlatArray[Pga3dSphere](1)
  // since the last [[tell]]
  private val changed = new BitSet
  private val moved = new BitSet
  /** another object than before */
  private val added = new BitSet

  def isTracked: Boolean = !tracks.isEmpty

  /** its shadow is among those of what moves */
  def isMoving(slot: Int): Boolean = moving.get(slot) && !added.get(slot)

  def nextMoving(slot: Int): Int = moving.nextSetBit(slot)

  def nextCasting(slot: Int): Int = isCasting.nextSetBit(slot)

  def add(): CasterTrack = {
    if (!isTracked) begin()
    val track = new CasterTrack(this)
    tracks.add(track)
    track
  }

  def remove(track: CasterTrack): Unit = {
    if (tracks.remove(track) && !isTracked) {
      forgetChanges()
      val were = moving
      moving = new BitSet
      isCasting = new BitSet
      eachOf(were)(slot => if (objects.partAt(slot) != null) objects.writeBounds(slot))
    }
  }

  /** they are given to other objects */
  def come(first: Int, count: Int): Unit = if (isTracked) {
    reserve(Math.max(first + count, objects.room))
    added.set(first, first + count)
    moved.clear(first, first + count)
    changed.set(first, first + count)
  }

  def gone(first: Int, count: Int): Unit = if (isTracked) {
    added.clear(first, first + count)
    moved.clear(first, first + count)
    changed.set(first, first + count)
  }

  /** in place or in shape, or it has just come */
  def move(first: Int, count: Int): Unit = if (isTracked) {
    moved.set(first, first + count)
    changed.set(first, first + count)
  }

  /** hidden, shown, of another version or material */
  def change(first: Int, count: Int): Unit = if (isTracked) changed.set(first, first + count)

  /** It is drawn in another one from now on and is else what it was at the last [[tell]]: told at once. */
  def changeVersion(slot: Int): Unit = if (isCasting.get(slot)) {
    if (moving.get(slot)) tellMove(slot, before = slot, after = slot) else tellStill(slot)
  }

  /** Once the spheres are those of this frame.
   *
   * @param frame the same for all viewpoints of a frame, one more in the next */
  def tell(frame: Int): Unit = {
    if (frame != lastFrame) {
      lastFrame = frame
      eachOf(moving)(slot => if (sways(objects.partAt(slot)) || frame - movedIn(slot) >= framesToRest) changed.set(slot))
    }
    eachOf(changed)(tellOf)
    forgetChanges()
  }

  private def tellOf(slot: Int): Unit = {
    val part = objects.partAt(slot)
    val isNew = added.get(slot)
    val was = isCasting.get(slot)
    val wasMoving = moving.get(slot)
    val is = part != null && part.casts
    val hasMoved = moved.get(slot) && !isNew
    if (hasMoved) movedIn(slot) = lastFrame
    val isMoving = is && (sways(part) || hasMoved || (wasMoving && !isNew && lastFrame - movedIn(slot) < framesToRest))

    val now = movedIn.length
    if (is) writeBall(part.nn, slot, to = now)
    if (was && !wasMoving) tellStill(slot)
    if (is && !isMoving && !(was && !wasMoving && balls(slot) == balls(now))) tellStill(now)
    if (wasMoving || isMoving) tellMove(slot, before = if (was) slot else now, after = if (is) now else slot)

    if (is) balls(slot) = balls(now)
    isCasting.set(slot, is)
    moving.set(slot, isMoving)
    if (part != null && isMoving != (wasMoving && !isNew)) {
      added.clear(slot)
      objects.writeBounds(slot)
    }
  }

  private def begin(): Unit = {
    // what has come and moved before anybody asked is no news
    objects.takeMoves()
    reserve(objects.room)
    for (slot <- FastRange(objects.slots.end)) {
      val part = objects.partAt(slot)
      if (part != null && part.casts) {
        isCasting.set(slot)
        writeBall(part, slot, to = slot)
        if (sways(part)) {
          moving.set(slot)
          objects.writeBounds(slot)
        }
      }
    }
  }

  private def forgetChanges(): Unit = {
    changed.clear()
    moved.clear()
    added.clear()
  }

  private def reserve(slots: Int): Unit = {
    if (slots > movedIn.length) {
      val longer = Math.max(slots, 2 * movedIn.length)
      movedIn = java.util.Arrays.copyOf(movedIn, longer)
      val more = FlatArray[Pga3dSphere](longer + 1)
      System.arraycopy(balls.array, 0, more.array, 0, balls.array.length)
      balls = more
    }
  }

  private def writeBall(part: ScenePart, slot: Int, to: Int): Unit = balls(to) = {
    val sphere = objects.sphere(slot)
    Pga3dSphere(sphere.center, sphere.r + part.material.materialType.reach)
  }

  private def sways(part: ScenePart | Null): Boolean = part != null && part.material.materialType.movesShadow

  private def tellStill(ball: Int): Unit = {
    for (i <- FastRange(tracks.size)) tracks.get(i).addStill(balls, ball)
  }

  private def tellMove(slot: Int, before: Int, after: Int): Unit = {
    for (i <- FastRange(tracks.size)) tracks.get(i).addMove(slot, balls, before, after)
  }

  private inline def eachOf(slots: BitSet)(inline body: Int => Unit): Unit = {
    var slot = slots.nextSetBit(0)
    while (slot >= 0) {
      body(slot)
      slot = slots.nextSetBit(slot + 1)
    }
  }
}
