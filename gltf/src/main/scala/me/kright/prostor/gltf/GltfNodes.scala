package me.kright.prostor.gltf

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import me.kright.arrayview.ArrayView2d
import me.kright.gametools.matrix.determinant
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.gltf.json.{GltfFile, InstancingJson, NodeJson}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The tree of nodes: what a placement cannot hold is baked into the meshes. */
final class GltfNodes(file: GltfFile, meshes: GltfMeshes, accessors: GltfAccessors, limit: ByteLimit, notes: mutable.Growable[String],
                      root: GltfPlace)(using Arena) {
  private val baker = RestBaker()
  private val parents = Array.fill(file.nodes.size)("")

  def scene(): ArraySeq[Node] = {
    val (user, roots) = chosenScene()
    roots.flatMap(node(_, user, AffineSplit.id, depth = 1))
  }

  private def chosenScene(): (user: String, roots: ArraySeq[Int]) =
    if (file.scenes.isEmpty) {
      val children = file.nodes.iterator.flatMap(_.children).toSet
      val roots = file.nodes.indices.filterNot(children.contains).to(ArraySeq)
      if (roots.isEmpty && file.nodes.nonEmpty) root.refuse("every node has a parent, so there is a cycle")
      (user = "the file", roots = roots)
    } else {
      val index = file.scene.getOrElse(0)
      val scene = root.element(file.scenes, index, "scene")
      if (file.scenes.size > 1) {
        val others = file.scenes.indices.filter(_ != index).map(i => GltfPlace.label("scene", i, file.scenes(i).name))
        notes += root.note(s"left out: ${others.mkString(", ")}")
      }
      (user = s"scene $index", roots = scene.nodes)
    }

  /** @param parent what the errors call the one that names this node */
  private def node(index: Int, parent: String, parentSplit: AffineSplit, depth: Int): Option[Node] = {
    val json = (root / parent).element(file.nodes, index, "node")
    val label = GltfPlace.label("node", index, json.name)
    val place = root / label
    val other = parents(index)
    if (other.nonEmpty) place.refuse(s"it is a child of $other and of $parent: a cycle, or two parents")
    parents(index) = parent
    if (depth > GltfNodes.deepest) place.refuse(s"the tree is deeper than ${GltfNodes.deepest} nodes")

    split(json, parentSplit, place) match {
      case None =>
        notes += place.note("left out with its children, its scale is 0")
        None
      case Some(own) =>
        if (json.skin.isDefined) notes += place.note("its skin left out, the mesh stands as its vertices lie")
        val children = json.children.flatMap(node(_, label, own, depth + 1))
        Some(assembled(json, json.name.getOrElse(s"node $index"), own, children, place))
    }
  }

  /** None when it is flat */
  private def split(json: NodeJson, parent: AffineSplit, place: GltfPlace): Option[AffineSplit] = {
    val result = json.matrix match {
      case Some(columns) =>
        val matrix = GltfTransforms.matrix(place.numbers(columns, 16, "its matrix"), place)
        if (matrix.determinant == 0) None else Some(place.checked(parent.child(matrix)))
      case None =>
        val t = place.numbers(json.translation.getOrElse(ArraySeq(0.0, 0.0, 0.0)), 3, "its translation")
        val r = place.numbers(json.rotation.getOrElse(ArraySeq(0.0, 0.0, 0.0, 1.0)), 4, "its rotation")
        val s = place.numbers(json.scale.getOrElse(ArraySeq(1.0, 1.0, 1.0)), 3, "its scale")
        val scale = Pga3dVector(s(0), s(1), s(2))
        val rotation = GltfTransforms.rotor(r(0), r(1), r(2), r(3), place)
        if (GltfTransforms.isFlat(scale)) None
        else Some(place.checked(parent.child(Pga3dVector(t(0), t(1), t(2)), rotation, scale)))
    }
    for (own <- result) {
      val origin = own.place(Pga3dPoint.center)
      place.finite(origin.x + origin.y + origin.z, "its place")
    }
    result
  }

  private def assembled(json: NodeJson, name: String, own: AffineSplit, children: ArraySeq[Node], place: GltfPlace): Node = {
    val parts = json.mesh.fold(ArraySeq.empty[MeshPart])(meshes.parts(_, place)).map(part => MeshPart(part.mesh, part.material, use(json, place), limits(json, place)))
    GltfJson.extension[InstancingJson](json.extensions, GltfExtensions.instancing, place) match {
      case Some(instancing) if parts.nonEmpty =>
        val copies = GltfCopies.read(instancing, own.rest, accessors, limit, notes, place / GltfExtensions.instancing)
        withCopies(name, own.place, parts, children, copies, place)
      case _ => Node(name, own.place, baked(parts, own.rest, place), children)
    }
  }

  /** the mirrored copies stand in a child, so they move with the node */
  private def withCopies(name: String, at: Placement, parts: ArraySeq[MeshPart], children: ArraySeq[Node], copies: GltfCopies,
                         place: GltfPlace): Node = {
    val all = if (copies.mirrored.size == 0) children else {
      children :+ Node(s"$name mirrored", Placement.id, baked(parts, AffineSplit.mirrorX, place), ArraySeq.empty, copies.mirrored)
    }
    if (copies.plain.size == 0) Node(name, at, ArraySeq.empty, all) else Node(name, at, parts, all, copies.plain)
  }

  private def baked(parts: ArraySeq[MeshPart], rest: ArrayView2d[Double], place: GltfPlace): ArraySeq[MeshPart] =
    parts.map(part => MeshPart(place.checked(baker.bake(part.mesh, rest)), part.material, part.use, part.limits))

  private def use(json: NodeJson, place: GltfPlace): MeshUse =
    json.extras.get("prostor_use").map(GltfJson.string) match {
      case None => MeshUse.Drawn
      case Some(Some("collision")) => MeshUse.Collision
      case Some(Some("acoustic")) => MeshUse.Acoustic
      case Some(other) =>
        notes += place.note(s"prostor_use is ${other.fold("no string")(text => s"'$text'")}, not 'collision' or 'acoustic': it is drawn")
        MeshUse.Drawn
    }

  private def limits(json: NodeJson, place: GltfPlace): LodLimits = {
    def number(name: String, wanted: String)(isGood: Double => Boolean): Option[Double] = json.extras.get(name).flatMap { found =>
      val value = GltfJson.number(found).filter(isGood)
      if (value.isEmpty) notes += place.note(s"$name is not $wanted: it is left out")
      value
    }

    val most = number("prostor_lods", "a whole number from 1 on")(value => value >= 1 && value.isValidInt)
    val error = number("prostor_lod_error", "a number of metres, 0 or more")(_ >= 0)
    LodLimits(most.fold(Int.MaxValue)(_.toInt), error.getOrElse(Double.PositiveInfinity))
  }
}

object GltfNodes {
  private inline val deepest = 256
}
