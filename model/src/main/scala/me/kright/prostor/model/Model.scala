package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** @param notes what a reader or the import ignored or changed, in words */
final class Model(val root: Node, val notes: ArraySeq[String] = ArraySeq.empty) {

  /** @param path a name, or the end of a path when the name repeats: "wheel_fl", "front/wheel"; a whole path goes first */
  def node(path: String): Node =
    NodePaths.find(root, path)(_.name)(_.children)

  /** around all that is drawn, by the boxes of the meshes; a point at zero if nothing is */
  def box: Pga3dAABB = {
    var box = Placement.noBox
    visit { (place, _, part) =>
      if (part.use == MeshUse.Drawn) box = box.union(place.around(part.mesh.box))
    }
    if (box.min.x <= box.max.x) box else Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 0))
  }

  /** calls `f` for each part, once for each copy */
  def visit(f: (placeInModel: Placement, node: Node, part: MeshPart) => Unit): Unit =
    visit(root, Placement.id, f)

  /** calls `f` once for each different material */
  def withMaterials(f: Material => Material): Model = {
    val replaced = mutable.HashMap.empty[Material, Material]
    new Model(
      root.mapParts(part => MeshPart(part.mesh, replaced.getOrElseUpdate(part.material, f(part.material)), part.use, part.limits)),
      notes)
  }

  private def visit(node: Node, parent: Placement, f: (Placement, Node, MeshPart) => Unit): Unit = {
    val place = parent * node.place
    val copies = node.copies
    for (part <- node.parts) {
      if (copies == null) f(place, node, part)
      else copies.foreach(copy => f(place * copy, node, part))
    }
    node.children.foreach(visit(_, place, f))
  }
}

object Model {
  def apply(root: Node): Model = new Model(root)

  def apply(mesh: Mesh, material: Material): Model =
    new Model(Node(mesh.name, parts = ArraySeq(MeshPart(mesh, material))))
}
