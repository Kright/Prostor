package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

class PlaceSuite extends AnyFunSuite {
  private def assertAt(place: Place, latitude: Double, longitude: Double): Unit =
    assert(Math.abs(place.middle.latitudeDegrees - latitude) < 1e-4 && Math.abs(place.middle.longitudeDegrees - longitude) < 1e-4, place)

  test("a place is told by its name, by a middle, by a link of the map with or without a marker") {
    assert(Place.read("Prague") == Places.prague)
    val square = Place.read(" 50.0865, 14.4114", size = 3000)
    assertAt(square, 50.0865, 14.4114)
    assert(square.halfX == 1500 && square.halfZ == 1500 && square.squareKilometres == 9)
    assertAt(Place.read("https://www.openstreetmap.org/#map=15/50.0865/14.4114"), 50.0865, 14.4114)
    assertAt(Place.read("https://www.openstreetmap.org/way/123#map=15/-33.8568/151.2153&layers=N"), -33.8568, 151.2153)
    assertAt(Place.read("https://www.openstreetmap.org/?mlat=48.8584&mlon=2.2945#map=17/48.85/2.29"), 48.8584, 2.2945)
  }

  test("a box is west, south, east, north, also in a link") {
    for (text <- Seq("14.39,50.07,14.43,50.09", "https://www.openstreetmap.org/export/embed.html?bbox=14.39%2C50.07%2C14.43%2C50.09&layer=mapnik")) {
      val box = Place.read(text)
      assertAt(box, 50.08, 14.41)
      assert(Math.abs(box.halfX - 1431) < 3 && Math.abs(box.halfZ - 1112) < 3)
    }
  }

  test("a file is a place by the bounds that it tells") {
    val file = Files.createTempFile("town", ".osm").nn
    try {
      Files.writeString(file, "<osm version=\"0.6\"><bounds minlat=\"50.07\" minlon=\"14.39\" maxlat=\"50.09\" maxlon=\"14.43\"/></osm>")
      assertAt(Place.read(file.toString), 50.08, 14.41)
    } finally Files.delete(file)
  }

  test("what is wrong is said in words") {
    def refusal(text: String, size: Double = 2000): String = intercept[OsmException](Place.read(text, size)).getMessage.nn

    assert(refusal("Atlantropa").contains("48.8583, 2.2945") && refusal("Atlantropa").length < 150)
    assert(refusal("14.43,50.09,14.39,50.07").contains("west,south,east,north"))
    assert(refusal("120,14").contains("latitude"))
    assert(refusal("https://www.openstreetmap.org/way/123").contains("#map="))
    assert(refusal("50,14", size = 1e6).contains("300000 m"))
    for (large <- Vector("14.0,49.0,18.0,52.0", "14,50,18.9,50.1", "-180,-85,180,85", "-179.99,10,179.99,10.1", "https://www.openstreetmap.org/export/embed.html?bbox=14,49,18,52")) assert(refusal(large).contains("up to 300 km along a side"), large)
    assert(refusal("a\u0000b").contains("no file with a map"))
  }

  test("a file that is no map, or an empty one, is refused in words") {
    for ((name, content) <- Vector("town.osm" -> "<osm/>", "town.osm" -> "", "town.osm" -> "<osm><node id=\"1\" lat=\"50\" lon=\"14\"/></osm>", "town.osm.gz" -> "plain", "town.json" -> "{", "town.osm.pbf" -> "plain", "town.txt" -> "plain")) {
      val folder = Files.createTempDirectory("maps").nn
      val file = Files.writeString(folder.resolve(name), content).nn
      try assert(intercept[OsmException](Place.read(file.toString)).getMessage.nn.length > 20, name)
      finally {
        Files.delete(file)
        Files.delete(folder)
      }
    }
  }

  test("the cells of a place hold it, and the middle ones go first") {
    val place = Place.around("square", GeoPoint.ofDegrees(50, 14), 2000)
    assert(place.cells == CellRange(-2, -2, 1, 1, RegionCell.side))
    assert(place.cells.cells.take(4).map(cell => (cell.ix, cell.iz)).toSet == Set((-1, -1), (0, -1), (-1, 0), (0, 0)))
    assert(Place.around("larger", GeoPoint.ofDegrees(50, 14), 2001).cells == CellRange(-3, -3, 2, 2, RegionCell.side))
  }
}
