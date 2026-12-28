package me.kright.prostor.examples.drift

import me.kright.prostor.acoustics.{AcousticMaterial, AcousticMesh, AcousticPart}
import me.kright.prostor.examples.town.Town
import me.kright.prostor.model.{Placement, SolidMesh}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The old town for the ear: its houses, the church and the gates as plain boxes, and the ground between them. Rays need no windows and cornices. */
object TownWalls {
  def mesh(): AcousticMesh = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    val houses = for (building <- Town.buildings if building.edge == 0)
      yield AcousticPart(SolidMesh.box("house", building.box.localAABB), AcousticMaterial.brick, Placement(building.box.motor))
    val ground = AcousticPart(SolidMesh.faces("ground", ArraySeq(Town.plan.edge.corners)), AcousticMaterial.asphalt)
    new AcousticMesh("houses", houses :+ ground)
  }
}
