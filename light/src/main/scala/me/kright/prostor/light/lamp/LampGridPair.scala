package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.light.{LampGrid, LampVolume}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import java.util.BitSet
import java.util.concurrent.Executor

/** The grid of many lamps: one is read while another takes the changes on a thread of `executor` and then comes in its place. So what is [[put]] is in
 * [[ready]] some frames later, at once with an executor that runs where it is called. */
private[light] final class LampGridPair(room: Int, executor: Executor)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val near = scope(new KeptNumbers("lamps/near"))
  private val whole = scope(new KeptNumbers("lamps/whole"))
  private var front = new LampGrid(room)
  private var back = new LampGrid(room)

  /** as they are to be */
  private val volumes = FlatBuffer[LampVolume]()
  /** since the last task was begun */
  private val changed = new BitSet
  /** what `back` lacks of the last one that was */
  private val missed = new BitSet
  private val task = new LampGridTask
  /** [[update]]s since it was begun */
  private var updates = 0

  /** by the last [[update]] */
  def ready: LampGrid = front

  inline def put(number: Int, volume: LampVolume): Unit = {
    while (volumes.size <= number) volumes += LampVolume.none
    if (!volumes(number).coversAs(volume)) {
      volumes(number) = volume
      changed.set(number)
    }
  }

  def remove(number: Int): Unit = if (number < volumes.size) put(number, LampVolume.none)

  /** Once before each list. `ready` may be another one after it.
   *
   * @param renewed takes the lamps that it may have otherwise */
  inline def update(viewpoint: Pga3dPoint)(inline renewed: Int => Unit): Unit = {
    if (takeDone() || begin(viewpoint) && takeDone()) for (i <- FastRange(task.count)) renewed(task.numberOf(i))
  }

  /** a step of [[update]], which is inline
   *
   * @return whether `ready` is another one now */
  def takeDone(): Boolean = {
    if (task.isIdle) return false
    updates += 1
    // all threads of the executor may be busy for seconds
    if (updates > LampGridPair.patience) task.run()
    if (!task.isDone) return false

    task.end()
    val before = front
    front = back
    back = before
    true
  }

  /** a step of [[update]]
   *
   * @return whether there was anything to do */
  def begin(viewpoint: Pga3dPoint): Boolean = {
    if (!task.isIdle || changed.isEmpty && (front.end == 0 || !front.near.isOff(viewpoint))) return false

    missed.or(changed)
    task.begin(back, missed, volumes, viewpoint)
    missed.clear()
    missed.or(changed)
    changed.clear()
    updates = 0
    executor.execute(task)
    true
  }

  def write(list: VulkanCommandList, origin: Pga3dPoint): GpuAddress[LampGridRow] = {
    val ofWhole = whole.send(list, front.whole.numbers)
    val ofNear = if (front.near.isEmpty) ofWhole else near.send(list, front.near.numbers)
    list.write(front.row(ofNear, ofWhole, origin))
  }

  override def close(): Unit = scope.close()
}


private[light] object LampGridPair {
  /** half a second or a whole one: the loop takes ten milliseconds for thousands of lamps */
  private inline val patience = 60
}
