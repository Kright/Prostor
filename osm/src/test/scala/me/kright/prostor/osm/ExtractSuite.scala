package me.kright.prostor.osm

import com.sun.net.httpserver.HttpServer
import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.net.{InetAddress, InetSocketAddress}
import java.nio.file.{Files, Path}
import java.time.Duration
import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue, CountDownLatch, Executors}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

class ExtractSuite extends AnyFunSuite {
  private def withFile[T](map: OsmMap)(take: Path => T): T = {
    val file = Files.createTempFile("invented", ".osm.pbf").nn
    try {
      PbfSketch.write(map, file)
      take(file)
    } finally Files.delete(file)
  }

  private def cutOf(sketch: MapSketch, cells: ArraySeq[WorldCell], threads: Int = 4): Map[WorldCell, MapFeatures] = withFile(sketch.map) { path =>
    Using.resources(new PbfFile(path), new SideBySide(threads)) { (file, workers) =>
      val range = CellRange(cells.map(_.ix).min, cells.map(_.iz).min, cells.map(_.ix).max, cells.map(_.iz).max, RegionCell.side)
      val boxes = sketch.frame.boxesAround(range.west - 250, range.north - 250, range.east + 250, range.south + 250)
      val piece = new ExtractReader(file, sketch.frame, boxes, workers, _ => ()).read()
      val written = new ConcurrentHashMap[WorldCell, MapFeatures]
      new PieceCutter(piece, workers, isOpenSea = false, _ => ()).cut(cells, (_, cut) => for ((cell, features) <- cut) assert(written.put(cell, features) == null))
      written.asScala.toMap
    }
  }

  private def told(features: MapFeatures): Set[String] = {
    // an extract knows places to 1e-7 degrees, a centimetre
    def places(points: me.kright.gametools.flatarray.FlatArray[GroundPoint]): String = points.array.map(value => Math.round(value * 10)).mkString(",")
    (features.spots.map(spot => s"${spot.id} ${spot.tags}") ++ features.lines.map(line => s"${line.id} ${line.tags} ${line.nodes.mkString(",")}") ++
      features.areas.map(area => s"${area.id} ${area.tags} ${Math.round(area.shape.area / 10)} ${area.shape.holes.length}")).toSet
  }

  test("an extract and the same map read at once give the same cells") {
    val town = InventedTowns.town()
    val range = CellRange(-1, -1, 0, 0, RegionCell.side)
    val cutter = new CellCutter(range)
    cutter.add(town.features(range))
    val expected = cutter.result.toMap
    val cut = cutOf(town, range.cells)

    assert(cut.keySet == expected.keySet)
    for ((cell, features) <- expected) assert(told(cut(cell)) == told(features), cell)
  }

  test("a lake that only reaches into the place comes with its far shore, made of ways that are not in sight") {
    val map = new MapSketch
    val near = map.line()((3000, 100), (100, 100), (100, 400), (3000, 400))
    val far = map.line()((3000, 400), (6000, 400), (6000, 100), (3000, 100))
    val island = map.ring()((5000, 200), (5100, 200), (5100, 300))
    map.multipolygon("natural" -> "water")(near, far)(island)
    val lake = cutOf(map, ArraySeq(WorldCell(0, 0, RegionCell.side)))(WorldCell(0, 0, RegionCell.side)).areas

    assert(lake.length == 1 && Math.abs(lake(0).shape.area - 400 * 300) < 10 && Math.abs(lake(0).wholeArea - (5900 * 300 - 5000)) < 100)
  }

  test("a cell in the open sea is wet, though the coast is in another block") {
    val map = new MapSketch
    map.line("natural" -> "coastline")((9000 to -9000 by -300).map(z => (100.0, z.toDouble))*)
    val cut = cutOf(map, ArraySeq(WorldCell(0, 0, RegionCell.side), WorldCell(12, 0, RegionCell.side), WorldCell(-1, 0, RegionCell.side)))

    assert(Math.abs(cut(WorldCell(12, 0, RegionCell.side)).areas.map(_.shape.area).sum - 250_000) < 1 && cut(WorldCell(-1, 0, RegionCell.side)).areas.isEmpty)
    assert(Math.abs(cut(WorldCell(0, 0, RegionCell.side)).areas.map(_.shape.area).sum - 200_000) < 100)
  }

  test("two maps beside each other give the same as one, a shore in both of them once") {
    val town = InventedTowns.town()
    val whole = MapPiece.of(town.map, town.frame)
    val (west, east) = (town.map.nodes.partition(node => town.frame.toGround(node.place).x < 30))
    def around(nodes: ArraySeq[OsmNode]): MapPiece = {
      val ids = nodes.map(_.id).toSet
      val ways = town.map.ways.filter(_.nodes.exists(ids.contains))
      val all = ways.flatMap(_.nodes).toSet ++ ids
      MapPiece.of(new OsmMap(town.map.nodes.filter(node => all.contains(node.id)), ways, town.map.relations), town.frame)
    }
    val together = MapPiece.together(Array(around(west), around(east)))

    assert(together.nodes.ids.sameElements(whole.nodes.ids) && together.ways.map(_.id).sorted.sameElements(whole.ways.map(_.id).sorted))
    assert(together.spots.length == whole.spots.length && together.relations.length == whole.relations.length)
  }

  test("what is broken is counted once, in however many blocks it is") {
    val map = new MapSketch
    val open = map.line()((-4000, 10), (4000, 10), (4000, 400))
    map.multipolygon("natural" -> "wood")(open)()
    val broken = Using.resource(new SideBySide(4))(workers => new PieceCutter(MapPiece.of(map.map, map.frame), workers, isOpenSea = false, _ => ()).cut(CellRange(-8, -1, 7, 0, RegionCell.side).cells, (_, _) => ()))
    assert(broken.size == 1)
  }

  test("a place in the open sea is wet to its edges") {
    val cells = CellRange(-2, -2, 1, 1, RegionCell.side).cells
    val wet = new ConcurrentHashMap[WorldCell, MapFeatures]
    Using.resource(new SideBySide(2))(workers => new PieceCutter(MapPiece.of(new MapSketch().map, new MapSketch().frame), workers, isOpenSea = true, _ => ()).cut(cells, (_, cut) => for ((cell, features) <- cut) wet.put(cell, features)))
    assert(cells.forall(cell => CellReader.watersOf(cell, wet.get(cell).nn).map(_.shape.area).sum == 250_000))
  }

  test("one thread and many cut the same") {
    val cells = CellRange(-1, -1, 0, 0, RegionCell.side).cells
    val (one, many) = (cutOf(InventedTowns.town(), cells, threads = 1), cutOf(InventedTowns.town(), cells, threads = 8))
    for (cell <- cells) assert(one(cell).areas.map(_.id) == many(cell).areas.map(_.id) && one(cell).lines.map(_.id) == many(cell).lines.map(_.id))
  }

  test("a place is told by the box of an extract, and a broken one is refused in words") {
    withFile(InventedTowns.town().map) { path =>
      val place = Place.read(path.toString)
      assert(Math.abs(place.halfX - 475) < 30 && Math.abs(place.halfZ - 700) < 5)

      Files.write(path, Files.readAllBytes(path).nn.dropRight(20))
      assert(intercept[OsmException](Place.read(path.toString)).getMessage.nn.contains("only a part"))
      Files.writeString(path, "<html>not found</html>")
      assert(intercept[OsmException](Place.read(path.toString)).getMessage.nn.contains("is no .osm.pbf"))
    }
  }

  private def cornersOf(place: Place): ArraySeq[GeoPoint] =
    for (x <- ArraySeq(-1, 0, 1); z <- ArraySeq(-1, 0, 1)) yield place.frame.toEarth(GroundPoint(x * place.halfX, z * place.halfZ))

  private def chosen(place: Place, regions: ArraySeq[ExtractRegion], here: String = "", isLand: GeoPoint => Boolean = _ => true): Set[String] =
    names(Extracts.choose(cornersOf(place), Extracts.cities, regions, _.file == here, isLand).extracts)

  private def names(extracts: ArraySeq[Extract]): Set[String] = extracts.map(_.file.stripSuffix(".osm.pbf")).toSet

  /** @param west and `east` in degrees; from 40 to 50 degrees to the north */
  private def region(name: String, west: Double, east: Double, parent: String = "null"): String =
    s"""{"type": "Feature", "properties": {"id": "$name", "parent": $parent, "urls": {"pbf": "https://nowhere/x/$name.osm.pbf"}}, "geometry": {"type": "MultiPolygon", "coordinates": [[[[$west, 40], [$east, 40], [$east, 50], [$west, 50], [$west, 40]]]]}}"""

  private def regionsOf(features: String*): ArraySeq[ExtractRegion] = Extracts.regions(s"""{"type": "FeatureCollection", "features": [${features.mkString(", ")}]}""".getBytes("UTF-8").nn)

  test("a city is taken from its own extract, any other place from the smallest regions that hold it, or from what is here already") {
    val regions = regionsOf(region("large", 0, 40), region("small", 18, 23), region("aside", 23, 25))
    val onBorder = Place.around("border", GeoPoint.ofDegrees(45, 23), 20_000)

    assert(Extracts.choose(cornersOf(Places.moscow), Extracts.cities, fail("no region is asked for"), _ => false, _ => true).extracts.map(_.file) == ArraySeq("Moscow.osm.pbf"))
    assert(chosen(Places.belgrade, regions) == Set("small") && chosen(Places.belgrade, regions, here = "large.osm.pbf") == Set("large"))
    assert(chosen(onBorder, regions) == Set("small", "aside"))
    assert(chosen(Place.around("shore", GeoPoint.ofDegrees(50, 20), 20_000), regions) == Set("small"))
    assert(chosen(Place.around("sea", GeoPoint.ofDegrees(0, -30), 20_000), regions) == Set.empty[String])

    val island = regionsOf(region("continent", 0, 60), region("island", 18, 23, parent = "\"continent\""))
    assert(chosen(onBorder, island) == Set("island"), "beyond the island is the sea, for which no continent is loaded")
  }

  test("of an island no extract of the land beyond the strait is taken, though its outline goes far out into the sea, and at a border on land both are") {
    val regions = regionsOf(region("island", 18, 23), region("beyond", 23, 25))
    val strait = Place.around("strait", GeoPoint.ofDegrees(45, 23), 20_000)

    def onIsland(point: GeoPoint): Boolean = point.longitudeDegrees < 22.95

    def silent(point: GeoPoint): Boolean = throw new OsmException("the server of heights answers 503")

    val choice = Extracts.choose(cornersOf(strait), Extracts.cities, regions, _ => false, onIsland)
    assert(names(choice.extracts) == Set("island") && names(choice.leftOut) == Set("beyond"))
    assert(chosen(strait, regions, isLand = point => onIsland(point) || point.longitudeDegrees > 23.05) == Set("island", "beyond"), "land on both shores")
    assert(chosen(strait, regions, isLand = _ => false) == Set("island", "beyond") && chosen(strait, regions, isLand = silent) == Set("island", "beyond"))

    def here(isLand: GeoPoint => Boolean): ExtractChoice | Null = Extracts.here(cornersOf(strait), Extracts.cities, regions, _.file == "island.osm.pbf", isLand)

    assert(names(here(onIsland).nn.extracts) == Set("island") && here(_ => true) == null)
  }

  test("a large file that breaks off, and then stalls, goes on by itself and comes out whole") {
    val content = Array.tabulate(3_000_000)(i => (i * 31 >> 7).toByte)
    val asked = new ConcurrentLinkedQueue[String]
    val stalled = new CountDownLatch(1)
    val threads = Executors.newCachedThreadPool().nn
    val http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress, 0), 0).nn
    http.createContext("/", exchange => {
      val headers = exchange.getResponseHeaders.nn
      if (exchange.getRequestMethod == "HEAD") {
        headers.set("Content-Length", content.length.toString)
        exchange.sendResponseHeaders(200, -1)
      } else {
        val range = exchange.getRequestHeaders.nn.getFirst("Range")
        asked.add(String.valueOf(range))
        val from = if (range == null) 0 else range.stripPrefix("bytes=").stripSuffix("-").toInt
        exchange.sendResponseHeaders(if (range == null) 200 else 206, content.length - from)
        val body = exchange.getResponseBody.nn
        if (asked.size == 3) body.write(content, from, content.length - from) else body.write(content, from, (content.length - from) / 2)
        body.flush()
        if (asked.size == 2) stalled.await()
      }
      exchange.close()
    })
    http.setExecutor(threads)
    http.start()
    val folder = Files.createTempDirectory("extracts").nn
    val file = folder.resolve("town.osm.pbf")
    try Using.resource(new MapServer(_ => (), patience = Duration.ofMillis(300))) { server =>
      val address = s"http://localhost:${http.getAddress.getPort}/town.osm.pbf"
      Files.write(folder.resolve("town.osm.pbf.7.0.part"), Array[Byte](1))
      server.fetchLarge(address, file)

      assert(java.util.Arrays.equals(Files.readAllBytes(file), content))
      val ranges = asked.asScala.toVector
      assert(ranges.length == 3 && ranges(0) == "null" && ranges.tail.map(_.stripPrefix("bytes=").stripSuffix("-").toInt).sliding(2).forall(two => two(0) > 0 && two(1) > two(0)))
      assert(folder.toFile.list.nn.toSeq == Seq("town.osm.pbf"))
    } finally {
      stalled.countDown()
      http.stop(0)
      threads.shutdown()
      folder.toFile.listFiles.nn.foreach(left => Files.delete(left.nn.toPath))
      Files.delete(folder)
    }
  }
}
