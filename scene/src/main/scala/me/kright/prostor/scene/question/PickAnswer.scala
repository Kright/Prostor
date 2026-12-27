package me.kright.prostor.scene.question

import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.scene.{SceneHit, given}
import me.kright.prostor.scene.gpu.PlacedPart

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What a list has drawn into a [[PickPicture]], read.
 *
 * @param origin   that the places are counted from
 * @param parts    as they were then, in the order of their slots
 * @param giveBack `picture` is for another list */
private[scene] final class PickAnswer(picture: PickPicture, origin: Pga3dPoint, eye: Pga3dPoint, parts: ArraySeq[PlacedPart], val giveBack: () => Unit) {
  def isReady: Boolean = picture.readbacks.last.ready != null

  def await(): Unit = {
    val _ = picture.readbacks.last.await()
  }

  /** as [[ScenePick.ready]] orders them */
  def hits: ArraySeq[SceneHit] = {
    val fromBack = picture.readbacks.map(_.ready.nn).reverse
    val found = mutable.LinkedHashMap[Int, (hit: SceneHit, distance: Double)]()
    for (texel <- PickPicture.nearestTexels) {
      // a marking may lie a little behind what it is drawn over
      var distance = Double.PositiveInfinity
      for (layer <- fromBack) {
        val first = texel.number * PickPicture.floatsOfTexel
        val slot = ScenePickData.objectOf(floatAt(layer, first + 3))
        if (slot >= 0) {
          val place = origin + Pga3dVector(floatAt(layer, first), floatAt(layer, first + 1), floatAt(layer, first + 2))
          distance = Math.min(distance, (place - eye).norm)
          if (!found.contains(slot)) found(slot) = (hitOf(slot, place, texel.pixels), distance)
        }
      }
    }
    // of equal distances what was in front goes first
    found.values.toArray.reverse.sortBy(one => (one.hit.pixels, one.distance)).map(_.hit).to(ArraySeq)
  }

  private def floatAt(texels: MemorySegment, i: Int): Float = texels.getAtIndex(ValueLayout.JAVA_FLOAT, i)

  private def hitOf(slot: Int, place: Pga3dPoint, pixels: Double): SceneHit = {
    val placed = partOf(slot)
    val ofStand = placed.count / placed.part.node.standCount
    SceneHit(placed.part, (slot - placed.firstSlot) / ofStand, place, pixels)
  }

  /** the last that begins at `slot` or before it */
  private def partOf(slot: Int): PlacedPart = parts(Bisection.searchIndex(0, parts.length)(parts(_).firstSlot <= slot))
}

