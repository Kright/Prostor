package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Using

class BridgeMakerSuite extends AnyFunSuite {
  private val cells = CellRange(-10, -10, 9, 9, RegionCell.side)
  private val heights = RegionHeights.of(cells, at => 60 + 12 * Math.sin(at.x / 400) + 9 * Math.cos(at.z / 300), ArraySeq.from(-10 to 9).map(i => RegionWater(1, GroundShape.rectangle(-60, i * 500, 90, i * 500 + 500), WaterKind.River)))

  /** bridges over a river, one over a border of blocks, a long viaduct, ramps to it, and steps that begin in a cell without a bridge */
  private val map: MapSketch = {
    val map = new MapSketch
    for (z <- -4800 to 4800 by 700) {
      map.line("highway" -> "secondary")((-1200, z), (-150, z))
      map.line("highway" -> "secondary", "bridge" -> "yes", "layer" -> "1")((-150, z), (0, z + 20), (150, z))
      map.line("highway" -> "secondary")((150, z), (1200, z))
    }
    map.line("highway" -> "motorway", "bridge" -> "yes", "layer" -> "2")((-4300 to 4300 by 300).map(x => (x.toDouble, 3950.0 + 0.02 * x))*)
    map.line("highway" -> "motorway")((-4900, 3864), (-4300, 3864))
    map.line("highway" -> "motorway")((4300, 4036), (4900, 4036))
    for (x <- -4100 to 4100 by 450) map.line("highway" -> "residential")((x, 3000), (x, 4900))
    map.line("highway" -> "footway", "bridge" -> "yes", "layer" -> "1")((2980, -2980), (2900, -2980))
    map.line("highway" -> "steps")((2980, -2980), (3040, -2985), (3075, -2990))
    map
  }

  test("bridges reckoned a group at a time and kept by blocks are to the centimetre those that are reckoned all at once") {
    val cutter = new CellCutter(cells)
    cutter.add(map.features(GroundShape.rectangle(-6000, -6000, 6000, 6000)))
    val ofCell = cutter.result.toMap
    val all = cells.cells.map(cell => CellReader.waysOf(cell, ofCell(cell), heights))
    val whole = BridgeDecks.of(all, heights)
    val byBlock = Using.resource(new SideBySide(4))(new BridgeMaker(cells.cells, cell => CellReader.waysOf(cell, ofCell(cell), heights), heights, _).result)
    assert(byBlock.size > 6 && whole.ways.size == 1)

    var pieces = 0
    for (cell <- all; own = byBlock.getOrElse(CellBlock.of(cell.square), BridgeDecks.none)) {
      for (street <- cell.streets) assert(own.carries(street) == whole.carries(street))
      for (street <- cell.streets if whole.carries(street); i <- 0 until street.nodes.length - 1) {
        val (from, to) = (street.nodes(i), street.nodes(i + 1))
        val key = (Math.min(from, to), Math.max(from, to))
        val (a, b) = (whole.pieces(key).points, own.pieces(key).points)
        assert(a.size == b.size && (0 until a.size).forall(k => Math.abs(a(k).y - b(k).y) < 0.01 && Math.abs(a(k).along - b(k).along) < 0.01), street)
        val (span, same) = (whole.spanOf(from, to).nn, own.spanOf(from, to).nn)
        assert(span.length == same.length && span.piers.sameElements(same.piers) && span.isArched == same.isArched)
        pieces += 1
      }
    }
    assert(pieces > 60)
  }
}
