package me.kright.prostor.scenery

import me.kright.prostor.loading.PartModel
import me.kright.prostor.model.{CellRange, Model, Node, WorldCell}
import me.kright.prostor.osm.{InventedTowns, MapSketch}
import me.kright.prostor.region.surface.CellGround
import me.kright.prostor.region.{GroundPlan, PaintCustom, RegionCell, RegionGroundKind}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class GroundLayerSuite extends AnyFunSuite {
  private val cells = CellRange(-1, -1, 0, 0, RegionCell.side)
  private val plans = InventedTowns.town().plans(cells)

  private def triangles(node: Node): Long = node.parts.map(_.mesh.indices.size / 3).sum + node.children.map(triangles).sum

  private def made[T](plan: RegionCell, detail: CellDetail)(use: Model => T): T = {
    val arena = Arena.ofShared.nn
    given Arena = arena
    try new GroundLayer(PaintCustom(isLeftHand = false, hasYellow = false)).things(plan, detail) match {
      case ArraySeq(ground: PartModel) => use(ground.make)
      case other => fail(s"the ground of a cell is one model, not $other")
    } finally arena.close()
  }

  test("a cell from afar is 500 triangles at most, one nearer has less than one before the eye") {
    for (plan <- plans.values) {
      val ArraySeq(near, middle, far) = ArraySeq(CellDetail.Near, CellDetail.Middle, CellDetail.Far).map(detail => made(plan, detail)(model => triangles(model.root))): @unchecked
      assert(far <= 500 && middle < near && near < 300_000, s"${plan.square}: $near, $middle, $far")
    }
  }

  test("a road of earth lies as high as the grass beside it, one of asphalt lower by a kerb") {
    for ((surface, down) <- ArraySeq("asphalt" -> CellGround.kerb, "dirt" -> 0.0)) {
      val map = new MapSketch
      map.line("highway" -> "unclassified", "surface" -> surface)((-100, 250), (600, 250))
      val ground = GroundPlan.of(map.plan)
      val cell = new CellGround(ground, hasKerbs = true, ArraySeq.empty, deck = null)
      val corners = ArraySeq.range(0, ground.pieces.corners.length).filter(corner => ground.uses(ground.pieces.regions(corner / 3)) == RegionGroundKind.Roadway)
      assert(corners.nonEmpty && corners.forall(corner => Math.abs(cell.heightOf(ground.pieces.corners(corner), corner) + down) < 1e-9), surface)
    }
  }

  test("a cell before the eye has its ground, paint and water as parts of their own") {
    val names = made(plans(WorldCell(0, 0, RegionCell.side)), CellDetail.Near)(_.root.parts.map(_.material.name).toSet)
    assert(Set("city ground", "city paint", "city water").subsetOf(names), names)
  }
}
