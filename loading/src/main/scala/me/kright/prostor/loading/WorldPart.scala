package me.kright.prostor.loading

import me.kright.gametools.pga3d.geom.Pga3dAABB

import scala.collection.immutable.ArraySeq

/** A place of a world and what stands there, all of it at once: what a [[WorldStreamer]] is given.
 *
 * @param name for who reads of it
 * @param box  in the world, around all that stands: how fine it has to be follows from the nearest point of it */
final class WorldPart(val name: String, val box: Pga3dAABB, things: PartThing*) {
  /** those with a place at least */
  val stands: ArraySeq[PartThing] = things.filter(_.places.size > 0).to(ArraySeq)

  override def toString: String = s"the part '$name'"
}
