package me.kright.prostor.scene

import me.kright.prostor.scene.caster.CasterMotion

/** Between which heights all that casts shadows stands: how long the shadows of a scene are by a low sun. A part of the things is looked at by each [[look]], so one that has come or gone is
 * known some calls later, a hundred for a hundred thousand things. */
final class CasterHeights private[scene](motion: CasterMotion) {
  /** of the things looked at since the first of them, and of all by the round before */
  private var lowest, wasLowest = Double.PositiveInfinity
  private var highest, wasHighest = Double.NegativeInfinity
  private var nextSlot = 0

  /** metres from the lowest to the highest place, 0 if nothing casts or before the first [[look]] */
  def span: Double = Math.max(Math.max(highest, wasHighest) - Math.min(lowest, wasLowest), 0)

  /** between [[Scene.select]] of a list and the next one */
  def look(): Unit = {
    var left = CasterHeights.atOnce
    var slot = motion.nextCasting(nextSlot)
    while (slot >= 0 && left > 0) {
      add(slot)
      left -= 1
      slot = motion.nextCasting(slot + 1)
    }
    if (slot >= 0) nextSlot = slot
    else {
      wasLowest = lowest
      wasHighest = highest
      lowest = Double.PositiveInfinity
      highest = Double.NegativeInfinity
      nextSlot = 0
    }
  }

  private def add(slot: Int): Unit = {
    val ball = motion.balls(slot)
    val y = ball.center.y
    // the ball around a wide field is as high as the field is wide; few balls go past what is known, and the box is asked for those
    if (y - ball.r < lowest || y + ball.r > highest) {
      if (ball.r - motion.objects.partAt(slot).nn.material.materialType.reach < CasterHeights.leastRadius) return

      val half = Math.min(halfHeight(slot), ball.r)
      lowest = Math.min(lowest, y - half)
      highest = Math.max(highest, y + half)
    }
  }

  /** of the box of the mesh, whose middle is that of the ball */
  private def halfHeight(slot: Int): Double = {
    val part = motion.objects.partAt(slot).nn
    if (part.material.materialType.givesHeight) return 0
    if (part.mesh.mayChange) return Double.PositiveInfinity

    val node = part.node
    val number = slot - part.firstSlot
    val ofStand = node.objectCount / node.standCount
    val stand = node.inWorld(number / ofStand)
    val place = if (node.copies == null) stand else stand * node.copies(number % ofStand)
    val size = part.mesh.mesh.box.size
    val pose = place.pose
    0.5 * place.scale * (Math.abs(pose.axisX.y) * size.x + Math.abs(pose.axisY.y) * size.y + Math.abs(pose.axisZ.y) * size.z) + part.material.materialType.reach
  }
}


private object CasterHeights {
  /** things a call, some microseconds */
  private inline val atOnce = 1024
  /** metres: a tenth of the finest texel. What is smaller casts nothing, and is hidden so, far below all else */
  private inline val leastRadius = 0.001
}
