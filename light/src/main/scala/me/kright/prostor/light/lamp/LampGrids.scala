package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.light.{FrameLamps, LampGrid, LampVolume}
import me.kright.prostor.vulkan.VulkanDevice

import java.util.concurrent.Executor
import java.util.{Arrays, BitSet}

/** Which of the two grids of a [[FrameLamps]] each lamp of a [[Lighting]] is in, by its number. One that has moved, or was lit, within a second is among those that move,
 * so the grid of those that stand is not built anew for one that blinks or stops at a crossing.
 *
 * In both a lamp would shine twice: one that begins to move or comes to rest stays where it is until the grid of those that stand is another one.
 *
 * @param executor fills that grid */
private[light] final class LampGrids(frame: FrameLamps, executor: Executor)(using VulkanDevice) extends AutoCloseable {
  private val standing = new LampGridPair(LampGrid.roomOfStill, executor)
  frame.others = standing
  /** by the last [[put]] */
  private val volumes = FlatBuffer[LampVolume]()
  /** frames */
  private var movedAt, litAt = new Array[Int](0)
  /** they stand and are among those that move, for [[standing]] is not ready for them */
  private val early = new BitSet
  private var frames = 0

  /** a frame begins */
  def begin(): Unit = frames += 1

  /** of so many numbers */
  def reserve(count: Int): Unit = {
    while (volumes.size < count) volumes += LampVolume.none
    val before = movedAt.length
    if (before < count) {
      movedAt = Arrays.copyOf(movedAt, 2 * count)
      litAt = Arrays.copyOf(litAt, 2 * count)
      FastRange.cfor(before, _ < movedAt.length, _ + 1)(forget)
    }
  }

  /** the number of the frame: a lamp that has changed is to be [[put]] in each till [[LampGrids.framesToRest]] later */
  def now: Int = frames

  /** the grid of those that stand has it, where it was when it was put there */
  def isStanding(number: Int): Boolean = standing.ready.has(number)

  /** no lamp of that grid has this number or a greater one */
  def end: Int = standing.ready.end

  def isMoving(number: Int): Boolean = frames - movedAt(number) < LampGrids.framesToRest

  /** of one that [[isStanding]]: whether that is too far from where it is now. A drive of a frame or two is not */
  inline def isElsewhere(number: Int, now: LampVolume): Boolean = {
    val before = standing.ready.volumes(number)
    // out of the cells it was put in, which are of 4 m at least
    val step = 2.0
    val turned = before.axis.antiDotI(now.axis)
    (now.place - before.place).norm > step || now.reach > before.reach + step || now.cosine < before.cosine - 0.1 || now.cosine > -1 && turned < 0.9
  }

  /** in this frame */
  def move(number: Int): Unit = movedAt(number) = frames

  def light(number: Int): Unit = litAt(number) = frames

  /** @param isOfFew it shines at once, if not too many come together */
  inline def put(number: Int, volume: LampVolume, isOfFew: Boolean): Unit = {
    volumes(number) = volume
    place(number, isOfFew)
  }

  def remove(number: Int): Unit = {
    forget(number)
    standing.remove(number)
    leaveMoving(number)
  }

  /** once before each list */
  def update(viewpoint: Pga3dPoint): Unit = {
    standing.update(viewpoint) { number =>
      if (isStanding(number)) leaveMoving(number) else if (isLit(number) && isMoving(number)) enterMoving(number)
    }
    frame.still = standing.ready
  }

  override def close(): Unit = standing.close()

  /** the step of [[put]], which is inline */
  def place(number: Int, isOfFew: Boolean): Unit = {
    if (!isLit(number)) {
      standing.remove(number)
      leaveMoving(number)
    }
    else if (isMoving(number)) {
      standing.remove(number)
      early.clear(number)
      enterMoving(number)
    }
    else {
      standing.put(number, volumes(number))
      if (frame.moving.has(number)) enterMoving(number)
      else if (!isStanding(number) && isOfFew && early.cardinality < LampGrids.mostEarly) {
        early.set(number)
        enterMoving(number)
      }
    }
  }

  private def isLit(number: Int): Boolean = frames - litAt(number) < LampGrids.framesToRest

  private def enterMoving(number: Int): Unit = if (!isStanding(number)) frame.moving.put(number, volumes(number))

  private def leaveMoving(number: Int): Unit = {
    early.clear(number)
    frame.moving.remove(number)
  }

  private def forget(number: Int): Unit = {
    movedAt(number) = LampGrids.longAgo
    litAt(number) = LampGrids.longAgo
  }
}


private[light] object LampGrids {
  /** about a second */
  inline val framesToRest = 60
  /** a tenth of a millisecond or two of the loop */
  inline val mostEarly = 200
  private inline val longAgo = -1_000_000
}
