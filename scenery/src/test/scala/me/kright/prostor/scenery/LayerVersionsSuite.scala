package me.kright.prostor.scenery

import me.kright.prostor.region.{DataHash, Region}
import me.kright.prostor.model.WorldCell
import me.kright.prostor.scenery.around.{InventedLand, LandSurface}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** What is seen from afar is kept on the disk by a number of its code. */
class LayerVersionsSuite extends AnyFunSuite {
  private val region = SketchedRegion.withAll

  private def ofFar(layer: Region => SceneryLayer): String = {
    val made = layer(region)
    DataHash.hash(region.cells.cells.map(cell => LayerHash.of(made, region.cell(cell), CellDetail.Far)).mkString)
  }

  private def ofLand: String = {
    val (around, layers) = (new InventedLand(region), ArraySeq(new GroundLayer(region), new HouseLayer, new GreenLayer(region)))
    // beside the region, with it, and far away
    val squares = ArraySeq(WorldCell(-2, 0, 500), WorldCell(0, 0, 2000), WorldCell(1, 1, 2000), WorldCell(-1, 0, 32_000))
    DataHash.hash((for (square <- squares; wide = new WideSquare(square, region, around); layer <- layers; thing <- layer.wide(wide)) yield LayerHash.of(thing)).mkString)
  }

  for ((name, version, before, now) <- ArraySeq[(String, Int, String, () => String)](
    ("GroundLayer", GroundLayer.version, "2 f7e9325306cf150e74c19180855603f22dee17df", () => ofFar(new GroundLayer(_))),
    ("HouseLayer", HouseLayer.version, "3 75bd0cd61a1bc395374c0340ff2c7eeab189df81", () => ofFar(_ => new HouseLayer)),
    ("GreenLayer", GreenLayer.version, "2 dc56c4250e9c1073db7dcf1778af408dcc49fd10", () => ofFar(new GreenLayer(_))),
    ("LandSurface", LandSurface.version, "3 4e0d26a94c1ea398a9251b131423aca615d3c800", () => ofLand))) test(s"what $name makes to be seen from afar has another version when it is another") {
    assume(System.getProperty("os.arch") == "amd64", "a sine may have another last bit elsewhere")
    val made = s"$version ${now()}"
    assert(made == before, s"raise `$name.version` by one, or who has run it before goes on seeing the old, and write here: $made")
  }
}
