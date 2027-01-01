package me.kright.prostor.loading

import me.kright.prostor.model.{LodLimits, Material, Mesh, MeshPart, Model, Node, Placement, WorldCell}

import java.lang.foreign.Arena
import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*

/** Squares made together: one model with a node for each of them. */
private[loading] object JoinedCells {
  def nameOf(cell: WorldCell): String = s"${cell.ix} ${cell.iz}"

  /** On the threads of the pool that it is called in.
   *
   * @param things of a square; null for one that is to be left out
   * @param from   what the model stands at, without a turn */
  def model(cells: ArraySeq[WorldCell], from: Placement)(things: WorldCell => ArraySeq[PartThing] | Null)(using Arena): Model = {
    val toModel = Placement.at(-from.pose.origin.x, -from.pose.origin.y, -from.pose.origin.z)
    val nodes = IntStream.range(0, cells.length).nn.parallel().nn.mapToObj { i =>
      val stands = things(cells(i))
      if (stands == null) None else Some(nodeOf(nameOf(cells(i)), stands.map(requireModel(_, cells(i))), toModel))
    }.nn.toList.nn
    Model(Node("cells", children = ArraySeq.from(nodes.asScala.flatten)))
  }

  private def requireModel(thing: PartThing, cell: WorldCell): PartModel = thing match {
    case model: PartModel if model.places.size == 1 => model
    case _ => throw new IllegalArgumentException(s"the square ${nameOf(cell)} is made together with others or kept in the cache, so all in it is a `PartModel` at one place: leave a `PartFile` to another form")
  }

  private def nodeOf(name: String, models: ArraySeq[PartModel], toModel: Placement)(using Arena): Node = {
    val places = models.map(_.places(0)).distinct
    val ofPlaces = for (place <- places) yield joined(name, models.filter(_.places(0) == place).map(_.make.root), toModel * place)
    if (ofPlaces.length == 1) ofPlaces(0) else Node(name, children = ofPlaces)
  }

  /** As few parts as there are materials: a world from afar is thousands of squares, and each part is an object of the scene. */
  def joined(name: String, roots: ArraySeq[Node], place: Placement)(using Arena): Node = {
    // in the order they come in: two runs are the same
    val joint = mutable.LinkedHashMap[(Material, LodLimits), ArrayBuffer[MeshPart]]()
    val others = ArrayBuffer[Node]()
    for (root <- roots) {
      if (root.place == Placement.id && root.copies == null && root.children.isEmpty) for (part <- root.parts) joint.getOrElseUpdate((part.material, part.limits), ArrayBuffer.empty) += part
      else others += root
    }
    val parts = for (((material, limits), alike) <- joint) yield MeshPart(if (alike.length == 1) alike(0).mesh else Mesh.joined(name, alike.map(_.mesh).toSeq*), material, limits = limits)
    new Node(name, place, ArraySeq.from(parts), ArraySeq.from(others))
  }
}
