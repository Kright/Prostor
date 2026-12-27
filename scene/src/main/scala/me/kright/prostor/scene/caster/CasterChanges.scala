package me.kright.prostor.scene.caster

import me.kright.gametools.flatarray.{FlatBuffer, FlatMutableView}
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.CasterMove
import me.kright.prostor.vulkan.VulkanCommandList

/** What one list is told by a [[CasterTrack]], or what waits for the next one. */
private[scene] final class CasterChanges {
  /** null while it waits, or is told and that list is submitted */
  var givenTo: VulkanCommandList | Null = null
  /** more than is worth telling one by one: the rest here is empty */
  var isEverything = false
  val still: FlatBuffer[Pga3dSphere] = FlatBuffer()
  val moving: FlatBuffer[CasterMove] = FlatBuffer()
  /** beside each of [[moving]] */
  var slots = new Array[Int](8)

  /** By the place of the balls: made to be arguments they would be allocated. */
  def addStill(balls: FlatMutableView[Pga3dSphere], index: Int): Unit = if (hasRoom) still += balls(index)

  /** see [[addStill]] */
  def addMove(slot: Int, balls: FlatMutableView[Pga3dSphere], before: Int, after: Int): Unit = if (hasRoom) {
    reserveSlots(moving.size + 1)
    slots(moving.size) = slot
    moving += CasterMove(balls(before), balls(after))
  }

  def addAll(from: CasterChanges): Unit = {
    if (from.isEverything || still.size + moving.size + from.still.size + from.moving.size > CasterChanges.most) becomeEverything()
    else if (!isEverything) {
      reserveSlots(moving.size + from.moving.size)
      System.arraycopy(from.slots, 0, slots, moving.size, from.moving.size)
      still ++= from.still
      moving ++= from.moving
    }
  }

  def becomeEverything(): Unit = {
    clear()
    isEverything = true
  }

  def clear(): Unit = {
    isEverything = false
    still.clear()
    moving.clear()
  }

  private def hasRoom: Boolean = {
    if (still.size + moving.size >= CasterChanges.most) becomeEverything()
    !isEverything
  }

  private def reserveSlots(count: Int): Unit = {
    if (count > slots.length) slots = java.util.Arrays.copyOf(slots, Math.max(count, 2 * slots.length))
  }
}


private object CasterChanges {
  /** a forest that comes at once is no news of its trees */
  inline val most = 65_536
}
