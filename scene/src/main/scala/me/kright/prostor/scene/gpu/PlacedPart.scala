package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.{ScenePart, ViewKind}


/** Objects of a part as they were when a list was recorded.
 *
 * @param firstSlot of `count` in a row
 * @param streams   of its mesh, which may have got others by now */
private[scene] final case class PlacedPart(part: ScenePart, firstSlot: Int, count: Int, chain: Int, streams: PooledStreams) derives CanEqual {
  def isHidden: Boolean = chain == ObjectBounds.none.chain

  def bucket: Int = ObjectBounds.bucket.of(chain)

  def isFor(kind: ViewKind): Boolean = (ObjectBounds.seenIn.of(chain) & kind.bit) != 0
}
