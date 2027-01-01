package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.land.*
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

class LandMakerSuite extends AnyFunSuite {
  private val cells = CellRange(-2, -2, 1, 1, RegionCell.side)
  private val frame = new MapSketch().frame

  private def landOf(map: MapSketch): LandMaker = new LandMaker(MapPiece.of(map.map, map.frame), cells)

  test("quarters with a street between them are one, small ones are left out, and the place is a hole in the land") {
    val map = new MapSketch
    map.box("landuse" -> "residential")(-3000, -3000, -10, 3000)
    map.box("landuse" -> "residential")(10, -3000, 3000, 3000)
    map.box("landuse" -> "industrial")(5000, 5000, 5100, 5100)
    val areas = landOf(map).areas

    assert(areas.length == 1 && areas(0).kind == AreaKind.Residential)
    assert(Math.abs(areas(0).shape.area - (6000 * 6000 - 2000 * 2000)) < 6000 && !areas(0).shape.contains(0, 0))
  }

  test("a river, a sea and a road go up to the place and not into it") {
    val map = new MapSketch
    map.line("natural" -> "coastline")((5000 to -5000 by -500).map(i => (4000.0, i * 3.0))*)
    map.line("waterway" -> "river")((-9000, 200), (0, 200), (3900, 250))
    map.line("highway" -> "primary")((-9000, -300), (-400, -300), (3500, -300))
    val land = landOf(map)

    assert(land.waters.map(_.kind) == ArraySeq(WaterKind.Sea) && Math.abs(land.waters(0).shape.area - 7000.0 * 22_000) < 100_000)
    assert(land.rivers.length == 2 && land.roads.length == 2)
    for (line <- land.rivers.map(_.line) ++ land.roads.map(_.line); x <- line.points.array.grouped(2).map(_(0))) assert(Math.abs(x) >= 1000 - 1e-9)
  }

  test("the ground goes from the place to the land without a step") {
    val (near, far) = (RegionHeights.level(100, 90), RegionHeights.level(140, 95))
    val land = new JoinedHeights(cells, near, far)
    assert(land.bed(900, 0) == 100 && land.bed(1000, 0) == 100 && land.bed(1500, 0) == 140 && land.bed(9000, 9000) == 140)
    for (x <- 990 until 1510) assert(Math.abs(land.bed(x + 1, 0) - land.bed(x, 0)) < 0.1)
    assert(land.water(1250, 0) == 92.5 && land.waterLevel == 90 && land.bedNormal(1250, 0).y == 1)
  }

  test("houses are counted by the share that is built up, and on bare ground only where the towns are bare") {
    val sites = LandHomes.sites(frame.boxesAround(-11_000, -11_000, 11_000, 11_000)(0), frame)
    val town = ArraySeq(OverviewArea(GroundShape.rectangle(-11_000, -11_000, 0, 11_000), AreaKind.Residential))
    val mapped = LandHomes.counted(sites, sites.flatMap(site => if (site.x < 0) ArraySeq(160, 80) else ArraySeq(0, 0)), town, ArraySeq.empty)
    val bare = LandHomes.counted(sites, sites.flatMap(site => if (site.x < 0) ArraySeq(160, 0) else ArraySeq(0, 0)), ArraySeq.empty, ArraySeq.empty)
    val (ofMapped, ofBare) = (LandHomes.between(cells, mapped), LandHomes.between(cells, bare))

    assert(!ofMapped.isBareTown && Math.abs(ofMapped.perHectare(-5000, 0) - 10) < 0.1 && ofMapped.height(-5000, 0) > 15)
    assert(ofBare.isBareTown && ofBare.perHectare(-9000, 0) > 9 && ofBare.perHectare(9000, 0) < 1)
  }

  test("an extract gives of the land what a server is asked for") {
    val map = new MapSketch
    map.box("landuse" -> "farmland")(2000, 2000, 5000, 5000)
    map.box("landuse" -> "farmland")(-3000, 2000, -2800, 2200)
    map.box("landuse" -> "residential")(-3000, -3000, -2800, -2800)
    map.line("highway" -> "residential")((2000, 0), (6000, 0))
    map.line("highway" -> "primary")((2000, 10), (2100, 10))
    val piece = MapPiece.of(map.map, map.frame)
    assert(LandQuestion.largeOf(piece, longest = 22_000).ways.map(way => way.tags.head).toSet == Set("landuse" -> "farmland", "landuse" -> "residential", "highway" -> "primary"))
    assert(LandQuestion.largeOf(piece, longest = 22_000).ways.length == 3)
  }

  test("houses of an extract are counted where a server counts them, those of four levels too") {
    val sites = LandHomes.sites(frame.boxesAround(-11_000, -11_000, 11_000, 11_000)(0), frame)
    val map = new MapSketch
    for (i <- 0 until 5) map.box("building" -> "yes", "building:levels" -> s"${i + 1}")(sites(7).x + i * 20, sites(7).z, sites(7).x + i * 20 + 9, sites(7).z + 9)
    map.box("building" -> "yes", "height" -> "14 m")(sites(8).x, sites(8).z, sites(8).x + 9, sites(8).z + 9)
    map.box("building" -> "yes")(sites(8).x + 300, sites(8).z, sites(8).x + 309, sites(8).z + 9)
    val counts = LandHomes.countsOf(MapPiece.of(map.map, frame), sites)
    assert(counts(14) == 5 && counts(15) == 2 && counts(16) == 1 && counts(17) == 1 && counts.sum == 9)
  }

  test("the land comes from the disk as it went there") {
    val file = Files.createTempFile("land", ".land").nn
    try {
      val line = new GroundLine(me.kright.gametools.flatarray.FlatArray(GroundPoint(1, 2), GroundPoint(3, 4)))
      val shape = GroundShape.rectangle(0, 0, 10, 10)
      val land = LandFeatures(ArraySeq(OverviewArea(shape, AreaKind.Wood)), ArraySeq(OverviewWater(shape, WaterKind.Sea)), ArraySeq(OverviewRoad(line, StreetKind.Trunk, 10)), ArraySeq(OverviewRiver(line, 12)),
        ArraySeq(LandHome(GroundPoint(5, 6), 7.5, 9, isBare = true)))
      FeatureFile.write(LandFeatures.of(land), file)
      val read = LandFeatures.read(FeatureFile.read(file))
      assert(read.areas(0).kind == AreaKind.Wood && read.waters(0).kind == WaterKind.Sea && read.roads(0).kind == StreetKind.Trunk && read.rivers(0).width == 12 && read.homes == land.homes)
      assert(read.areas(0).shape.area == 100 && read.roads(0).line.points(1) == GroundPoint(3, 4))
    } finally Files.delete(file)
  }
}
