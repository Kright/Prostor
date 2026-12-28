package me.kright.prostor.examples.town

import me.kright.prostor.model.{MeshPart, Node}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What a house, or another thing of the town, is made of: a mesh for each material that it has. */
final class TownSurfaces {
  val facade, roofs, windows, signs, cloth, clocks, water = new Surfaces

  def node(name: String, materials: TownMaterials)(using Arena): Node = {
    val parts = ArraySeq((facade, materials.facade), (roofs, materials.roof), (windows, materials.window), (signs, materials.sign), (cloth, materials.cloth),
      (clocks, materials.clock), (water, materials.water))
    new Node(name, parts = for ((surfaces, material) <- parts if !surfaces.isEmpty) yield MeshPart(surfaces.mesh(name), material))
  }
}
