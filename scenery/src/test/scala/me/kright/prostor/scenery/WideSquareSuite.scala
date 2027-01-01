package me.kright.prostor.scenery

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.{CellRange, RawImage, WorldCell}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.around.InventedLand
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, ValueLayout}
import scala.collection.immutable.ArraySeq

class WideSquareSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val kinds = ArraySeq(AreaKind.Farmland, AreaKind.Meadow, AreaKind.Grass, AreaKind.Scrub, AreaKind.Rock, AreaKind.Sand, AreaKind.Construction, AreaKind.Industrial, AreaKind.Railway, AreaKind.Parking)
  private val square = WorldCell(0, 0, 2000)
  private val cells = CellRange(0, 0, 3, 3, RegionCell.side)

  /** each cell is of one kind */
  private def regionAt(middle: GeoPoint): Region = {
    val heights = RegionHeights.of(cells, _ => 20, waters = Nil)
    new RegionOfCells("of kinds", cells, heights, middle)(at => RegionCell(at, heights, areas = ArraySeq(RegionArea(at.iz * 4 + at.ix, GroundShape.of(at), kindOf(at), at.side * at.side))))
  }

  private def kindOf(at: WorldCell): AreaKind = kinds((at.iz * 4 + at.ix) % kinds.length)

  /** the mean of its picture over a part of it, linear
   *
   * @param from in shares of the side */
  private def meanOf(things: ArraySeq[PartThing], from: (Double, Double), side: Double): ArraySeq[Double] = things.head match {
    case made: PartModel =>
      val image = made.make.root.parts.head.material.slot.nn.maps("picture").texture.image.asInstanceOf[RawImage]
      val texels = for (y <- ArraySeq.range((from(1) * image.height).toInt + 1, ((from(1) + side) * image.height).toInt - 1); x <- ArraySeq.range((from(0) * image.width).toInt + 1, ((from(0) + side) * image.width).toInt - 1)) yield 4L * (y * image.width + x)
      ArraySeq.tabulate(3)(channel => texels.map(at => SrgbCurve.toLinear((image.texels.get(ValueLayout.JAVA_BYTE, at + channel) & 255) / 255f).toDouble).sum / texels.length)
    case other => fail(s"$other")
  }

  for ((name, middle) <- ArraySeq("Prague" -> GeoPoint.ofDegrees(50.09, 14.42), "Nicosia" -> GeoPoint.ofDegrees(35.17, 33.36)))
    test(s"a square of four by four cells has the colours of the cells in it, at $name") {
      val region = regionAt(middle)
      val layer = new GroundLayer(region)
      val wide = layer.wide(new WideSquare(square, region, new InventedLand(region)))
      for (cell <- cells.cells) {
        val (own, seen) = (meanOf(layer.things(region.cell(cell), CellDetail.Far), (0, 0), 1), meanOf(wide, (cell.ix * 0.25, cell.iz * 0.25), 0.25))
        for (channel <- 0 until 3) assert(Math.abs(seen(channel) / own(channel) - 1) < 0.12, s"${kindOf(cell)}: $seen in the wide square, $own in the cell")
      }
    }

  test("a square with the border of the region in it goes on beyond it without a step") {
    val region = SketchedRegion.withAll
    val wide = new WideSquare(WorldCell(0, 0, 2000), region, new InventedLand(region))
    assert(wide.hasCells && wide.cells == ArraySeq(WorldCell(0, 0, RegionCell.side)))
    for (z <- 20 to 480 by 20) assert(Math.abs(wide.height(499, z) - wide.height(501, z)) < 1, z)
  }
}
