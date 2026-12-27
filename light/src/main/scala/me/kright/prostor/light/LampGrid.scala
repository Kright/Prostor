package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.light.lamp.{LampBlocks, LampCube, LampGridRow, LampStack}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.BitSet
import scala.collection.immutable.ArraySeq

/** Which lamps shine into a place: small cells around the viewpoint and a cube around all lamps, cut where they are many.
 *
 * @param room of the cells near the viewpoint, see [[LampBlocks]]. Lamps that move are better in a grid of their own, with less room: what they
 *             shine into is built anew each frame */
final class LampGrid(room: Int = LampGrid.roomOfStill) {
  private[light] val near = new LampBlocks(room)
  /** built when a lamp has changed, wherever the viewpoint is */
  private[light] val whole = new LampCube
  private var isWholeStale = false
  private[light] val volumes = FlatBuffer[LampVolume]()
  private val stack = new LampStack
  private var firstFree = 0
  private var changes = 0L

  /** another one after each change of a lamp */
  private[light] def version: Long = changes

  /** no lamp has this number or a greater one */
  def end: Int = firstFree

  /** @param number of the lamp, what cells hold; best without gaps, for all below the greatest are gone through */
  def put(number: Int, lamp: Lamp, pose: Pga3dMotor): Unit = put(number, LampVolume.of(lamp, pose))

  inline def put(number: Int, volume: LampVolume): Unit = {
    if (number >= volumes.size) makeRoom(number)
    if (!volumes(number).coversAs(volume)) {
      touch(number)
      volumes(number) = volume
      touch(number)
      if (volume.reach > 0) firstFree = Math.max(firstFree, number + 1) else dropLast()
      changes += 1
    }
  }

  def remove(number: Int): Unit = if (number < volumes.size) put(number, LampVolume.none)

  /** After all `put` and `remove`; `FrameLamps.write` does it.
   *
   * @return whether anything was built */
  def update(viewpoint: Pga3dPoint): Boolean = {
    val isWholeBuilt = isWholeStale
    if (isWholeStale) whole.build(volumes, stack)
    isWholeStale = false
    near.update(viewpoint, volumes) || isWholeBuilt
  }

  def has(number: Int): Boolean = number < volumes.size && volumes(number).reach > 0

  /** after [[update]]: adds the lamps that shine into a ball */
  private[light] def markLamps(x: Double, y: Double, z: Double, radius: Double, into: BitSet): Unit = whole.markLamps(volumes, x, y, z, radius, into)

  /** numbers of all lamps that may shine into a place, as shaders find them */
  def lampsAt(place: Pga3dPoint): ArraySeq[Int] = {
    if (near.has(place)) near.lampsAt(place) else if (whole.has(place)) whole.lampsAt(place) else ArraySeq.empty
  }

  /** There is a lamp in it.
   *
   * @param origin of the frame */
  private[light] def write(list: VulkanCommandList, origin: Pga3dPoint): GpuAddress[LampGridRow] = {
    val ofWhole = whole.write(list)
    val ofNear = if (near.isEmpty) ofWhole else near.write(list)
    list.write(row(ofNear, ofWhole, origin))
  }

  private[light] inline def row(ofNear: GpuAddress[Int], ofWhole: GpuAddress[Int], origin: Pga3dPoint): LampGridRow = {
    LampGridRow(near.row(ofNear, origin), whole.row(ofWhole, origin))
  }

  private def makeRoom(number: Int): Unit = while (volumes.size <= number) volumes += LampVolume.none

  private def dropLast(): Unit = while (firstFree > 0 && volumes(firstFree - 1).reach == 0) firstFree -= 1

  private def touch(number: Int): Unit = {
    isWholeStale = true
    near.touch(volumes, number)
  }
}


object LampGrid {
  /** 1 MB, about, at most: cells of 4 m for a thousand street lamps of 30 m, of 8 m where they reach 63 m */
  inline val roomOfStill = 240_000
  inline val roomOfMoving = 8_000
}
