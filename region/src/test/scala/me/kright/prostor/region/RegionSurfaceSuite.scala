package me.kright.prostor.region

import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class RegionSurfaceSuite extends AnyFunSuite {
  private def at(x: Double, z: Double): GroundPoint = GroundPoint(x, z)
  private val region = Region.of("toy", ArraySeq(
    Street.of(GroundLine.of(at(10, 200), at(180, 200)), StreetKind.Secondary), Street.of(GroundLine.of(at(180, 200), at(240, 200)), StreetKind.Secondary, bridge = BridgeStructure.StoneArches), Street.of(GroundLine.of(at(240, 200), at(480, 200)), StreetKind.Secondary)),
    buildings = ArraySeq(Building.of(GroundShape.rectangle(60, 220, 80, 232), levels = 3, roof = RoofShape.Hipped)),
    waters = ArraySeq(RegionWater.along(GroundLine.of(at(210, 0), at(210, 499)), width = 14)), ground = _ => 6)
  private val cell = region.cell(WorldCell(0, 0, RegionCell.side))

  private def materialOf(name: String): Material = Material(name, baseColor = LinearColor.white)

  test("a cell is a model in materials of the program, with its water and a bridge, metres for uv") {
    Using.resource(Arena.ofShared().nn) { arena =>
      given Arena = arena
      val model = RegionSurface.of(cell).model(cover => materialOf(cover.toString), materialOf("water"))
      val names = model.root.parts.map(_.material.name).toSet
      assert(Set("Asphalt", "Slabs", "Granite", "Paint", "Yard", "Ashlar", "water").subsetOf(names), names)
      val asphalt = model.root.parts.find(_.material.name == "Asphalt").get.mesh
      for (i <- 0 until asphalt.positions.size by 7) assert(Math.abs(asphalt.surface.u(i) - asphalt.positions(i).x) < 0.01)
      val box = model.box
      assert(box.min.x >= -250.01 && box.max.x <= 250.01 && box.min.y < 5 && box.max.y > 6)
    }
  }

  test("a house stands on its ground, counted from its foot") {
    Using.resource(Arena.ofShared().nn) { arena =>
      given Arena = arena
      val house = cell.buildings.head
      val body = HouseBody.of(house, below = 2)
      val (model, place) = (body.model(materialOf("walls"), materialOf("roof")), region.stand(house))
      assert(model.root.parts.map(_.material.name) == ArraySeq("walls", "roof"))
      assert(Math.abs(model.box.min.y + 2) < 1e-6 && Math.abs(model.box.max.y - house.height) < 1e-4 && Math.abs(model.box.min.x + 10.35) < 0.01)
      assert(Math.abs(place.pose.origin.x - 70) < 1e-9 && Math.abs(place.pose.origin.y - 6) < 1e-6)
    }
  }
}
