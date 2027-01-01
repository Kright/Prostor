package me.kright.prostor.osm

import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class RoofCustomSuite extends AnyFunSuite {
  /** two houses wall to wall, one alone, a block of flats; and nine roofs told as `told`, if it is one */
  private def houses(latitude: Double, longitude: Double, told: String = ""): ArraySeq[Building] = {
    val map = new MapSketch(GeoPoint.ofDegrees(latitude, longitude))
    map.box("building" -> "house")(100, 100, 108, 112)
    map.box("building" -> "house")(108, 100, 116, 112)
    map.box("building" -> "house")(150, 100, 160, 112)
    map.box("building" -> "apartments", "building:levels" -> "6")(200, 100, 250, 112)
    if (told.nonEmpty) for (i <- 0 until 9) map.box("building" -> "house", "roof:shape" -> told)(100 + i * 30, 300, 110 + i * 30, 310)
    map.plan.buildings.filter(_.foot.z < 200).sortBy(_.foot.x)
  }

  test("each land roofs by its custom: San Francisco, Rio, Cairo, Rome, Kyoto, Zermatt, and Prague as no other is told") {
    def roofs(latitude: Double, longitude: Double): ArraySeq[String] = houses(latitude, longitude).map(house => s"${house.roof} ${house.roofMaterial}")

    assert(roofs(37.80, -122.42) == ArraySeq("Flat Felt", "Flat Felt", "Hipped Shingles", "Flat Felt"))
    assert(roofs(-22.95, -43.17) == ArraySeq("Flat Concrete", "Flat Concrete", "Hipped Tiles", "Flat Felt"))
    assert(roofs(30.05, 31.24).forall(_ == "Flat Concrete"))
    assert(roofs(41.9, 12.48) == ArraySeq("Gabled Tiles", "Gabled Tiles", "Hipped Tiles", "Flat Felt"))
    assert(roofs(35.0, 135.77) == ArraySeq("Flat Felt", "Flat Felt", "Gabled DarkTiles", "Flat Felt"))
    assert(roofs(46.02, 7.75).forall(_.endsWith("Slates")))
    assert(roofs(50.08, 14.42) == ArraySeq("Gabled Tiles", "Gabled Tiles", "Gabled Tiles", "Flat Felt"))
  }

  test("a roof is lower in Rome than in Prague") {
    assert(houses(41.9, 12.48)(0).roofHeight < houses(50.08, 14.42)(0).roofHeight * 0.6)
  }

  test("where the map tells roofs they go before the custom of the land") {
    assert(houses(50.08, 14.42, told = "flat").forall(_.roof == RoofShape.Flat))
    assert(houses(30.05, 31.24, told = "gabled").forall(_.roof == RoofShape.Gabled))
  }

  test("a material that the map tells is that of the roof") {
    val map = new MapSketch
    map.box("building" -> "house", "roof:material" -> "copper")(100, 100, 108, 112)
    map.box("building" -> "church", "roof:shape" -> "dome")(200, 100, 208, 108)
    assert(map.plan.buildings.sortBy(_.foot.x).map(house => s"${house.roofMaterial}") == ArraySeq("Copper", "null"))
  }
}
