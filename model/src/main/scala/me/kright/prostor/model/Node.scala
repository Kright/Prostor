package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray

import scala.collection.immutable.ArraySeq

/**
 * @param place  relative to the parent
 * @param copies relative to the node: its parts, but not its children, are repeated at each of them; null is one copy at the node itself
 */
final class Node(val name: String,
                 val place: Placement = Placement.id,
                 val parts: ArraySeq[MeshPart] = ArraySeq.empty,
                 val children: ArraySeq[Node] = ArraySeq.empty,
                 val copies: FlatArray[Placement] | Null = null) {

  /** the same tree with other parts */
  def mapParts(f: MeshPart => MeshPart): Node =
    Node(name, place, parts.map(f), children.map(_.mapParts(f)), copies)
}
