package me.kright.prostor.osm

import me.kright.prostor.model.WorldCell
import me.kright.prostor.osm.land.LandSources
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import java.time.{Instant, LocalDate}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

/** What of a map is asked of a server, and what lies on the disk already. */
class MapSourcesSuite extends AnyFunSuite {
  private val sketch = new MapSketch(GeoPoint.ofDegrees(50.05, 14.45))
  private val today = LocalDate.now.toString

  /** a road and a wood that go through 10 km of land with a house every 200 m */
  private def land(houses: Int => Boolean = _ => true): OsmMap = {
    val map = new MapSketch(sketch.middle)
    map.line("highway" -> "primary", "name" -> "Long Road")((-5000 to 5000 by 250).map(x => (x.toDouble, 20.0))*)
    val steps = (-5000 to 5000 by 200).map(_.toDouble)
    val (north, south) = (map.line()(steps.map(x => (x, if (x == 0) -320.0 else -300.0))*), map.line()((steps.reverse.map(x => (x, -100.0)) :+ (-5000.0, -300.0)).prepended((5000.0, -300.0))*))
    map.multipolygon("natural" -> "wood")(north, south)()
    for (i <- 0 until 50 * 50 if houses(i); (x, z) = (i % 50 * 200 - 4900, i / 50 * 200 - 4900)) map.box("building" -> "house", "height" -> s"${5 + i % 7}")(x, z, x + 12, z + 9)
    map.map
  }

  private def at(x: Double, z: Double, size: Double = 2000): Place = Place.around("place", sketch.frame.toEarth(GroundPoint(x, z)), size)

  private def withCache[T](use: Path => T): T = {
    val folder = Files.createTempDirectory("maps").nn
    try use(folder) finally Using.resource(Files.walk(folder).nn)(_.iterator.nn.asScala.toVector).reverseIterator.foreach(Files.delete)
  }

  private def withServer[T](use: (SketchServer, Path) => T): T = Using.resource(new SketchServer(land()))(server => withCache(cache => use(server, cache)))

  private def open(place: Place, cache: Path, server: SketchServer): OsmRegion = Using.resource(server.client)(new RegionOpener(RegionStore.of(place, cache), _, _ => ()).open())

  private def refresh(place: Place, cache: Path, server: SketchServer): OsmRegion = Using.resource(server.client)(OsmRegion.refresh(place, cache, _, _ => ()))

  private def withoutNet[T](use: MapServer => T): T = Using.resource(new MapServer(_ => (), overpass = Vector("http://nowhere.invalid/api"), terrain = "http://nowhere.invalid"))(use)

  private def told(region: OsmRegion): Set[String] = (for {
    cell <- region.cells.cells
    features = region.store.features(cell).nn
    thing <- features.lines.map(line => s"${line.id} ${line.tags} ${line.nodes.mkString(",")}") ++ features.areas.map(area => s"${area.id} ${area.tags} ${Math.round(area.shape.area)} ${Math.round(area.wholeArea)}")
  } yield s"$cell $thing").toSet

  private def houses(region: OsmRegion): Int = region.cells.cells.map(region.cell(_).buildings.length).sum

  private def overlap(a: GeoBox, b: GeoBox): Boolean = GeoSquares.without(ArraySeq(a), b) != ArraySeq(a)

  /** none of the later questions is for what an earlier one has told */
  private def assertAskedOnce(server: SketchServer): Unit =
    for ((box, i) <- server.asked.zipWithIndex; before <- server.asked.take(i)) assert(!overlap(box, before), s"$box, $before")

  test("a place that was fetched is not asked for again, though its cells are gone, and opens without a net") {
    withServer { (server, cache) =>
      val first = open(at(0, 0), cache, server)
      assert(server.asked.length == 1 && houses(first) == 100 && first.day.toString == today)
      val before = told(first)
      open(at(0, 0), cache, server)
      Files.move(first.store.folder, cache.resolve("away"))
      assert(told(open(at(0, 0), cache, server)) == before && server.asked.length == 1)

      server.close()
      Files.move(first.store.folder, cache.resolve("away too"))
      assert(told(withoutNet(new RegionOpener(RegionStore.of(at(0, 0), cache), _, _ => ()).open())) == before)
      val refusal = withoutNet(client => intercept[OsmException](new RegionOpener(RegionStore.of(at(4000, 0), cache), client, _ => ()).open()))
      assert(refusal.getMessage.nn.contains("Is there a network?"))
    }
  }

  test("a place moved by 100 m, a larger one and one beside ask for what is not there yet alone, and have all that they would have by themselves") {
    withServer { (server, cache) =>
      open(at(0, 0), cache, server)
      for ((place, most) <- ArraySeq((at(100, -60), 2), (at(0, 0, size = 4000), 4), (at(2100, 300), 2), (at(1000, 100), 0))) {
        val before = server.asked.length
        val region = open(place, cache, server)
        assert(server.asked.length - before <= most, place)
        assertAskedOnce(server)
        assert(told(region) == withServer((other, empty) => told(open(place, empty, other))), place)
      }
    }
  }

  test("only a refresh fetches what is there, and throws the old away when the new is there") {
    withServer { (server, cache) =>
      val (place, beside) = (at(0, 0), at(2100, 0))
      val old = open(place, cache, server)
      val besideBefore = told(open(beside, cache, server))
      for (file <- filesOf(cache.resolve("fetched").resolve("map"))) Files.move(file, file.resolveSibling(file.getFileName.toString.replace(today, "2024-02-29")))
      server.map = land(houses = _ % 2 == 0)
      Files.move(old.store.folder, cache.resolve("away"))
      val again = open(place, cache, server)
      assert(houses(again) == 100 && again.day.toString == "2024-02-29" && server.asked.length == 2)

      val anew = refresh(place, cache, server)
      assert(houses(anew) == 50 && anew.day.toString == today && anew.key != again.key && !Files.exists(again.store.folder))
      assert(open(place, cache, server).key == anew.key && server.asked.length == 3)
      assert(told(open(beside, cache, server)) == besideBefore, "what is cut stays as it was")
    }
  }

  test("a refresh that fails leaves all as it was") {
    withServer { (server, cache) =>
      val before = open(at(0, 0), cache, server)
      val (features, files) = (told(before), filesOf(cache))
      withoutNet(client => intercept[OsmException](OsmRegion.refresh(at(0, 0), cache, client, _ => ())))
      assert(filesOf(cache).map(_.toString) == files.map(_.toString) && told(open(at(0, 0), cache, server)) == features)
    }
  }

  test("what an older answer tells of a thing on its border gives way to a newer one beside it") {
    withCache { cache =>
      val answers = MapAnswers.ofMap(cache)
      val (west, east) = (GeoBox.ofDegrees(50.04, 14.44, 50.06, 14.45), GeoBox.ofDegrees(50.04, 14.45, 50.06, 14.46))
      val map = new MapSketch(sketch.middle)
      map.line("highway" -> "primary")((-300, 0), (300, 0))
      val gone = map.line("highway" -> "service")((-300, 50), (300, 50))
      Using.resource(new SketchServer(map.map)) { server =>
        Using.resource(server.client)(_.fetch(OverpassQuestion.ofMap(west), answers.today(west).file, what = "a map"))
        val old = Files.move(answers.today(west).file, answers.today(west).file.resolveSibling("14.44,50.04,14.45,50.06 2025-01-01.json.gz"))
        server.map = new OsmMap(server.map.nodes, server.map.ways.filter(_.id != gone), ArraySeq.empty)
        Using.resource(server.client)(_.fetch(OverpassQuestion.ofMap(east), answers.today(east).file, what = "a map"))
        val both = answers.holding(ArraySeq(west, east)).nn
        assert(both.map(_.day.toString) == ArraySeq(today, "2025-01-01") && OsmMap.read(old).ways.length == 2)
        assert(MapAnswer.together(both).ways.map(_.tags("highway")) == ArraySeq("primary"))
      }
    }
  }

  test("an extract on the disk that has the place goes before any question, and answers that are newer go before it") {
    withServer { (server, cache) =>
      val prague = Extracts.cities.find(_.holds(sketch.middle)).get
      val file = cache.resolve("extracts").resolve(prague.extract.file).nn
      Files.createDirectories(file.getParent)
      PbfSketch.write(land(), file)
      Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2025-05-05T12:00:00Z")))
      val region = open(at(0, 0), cache, server)
      assert(server.asked.isEmpty && houses(region) == 100 && region.day.toString == "2025-05-05")
      assert(refresh(at(0, 0), cache, server).day.toString == today && server.asked.length == 1)
      Files.move(RegionStore.of(at(0, 0), cache).folder, cache.resolve("away"))
      assert(open(at(0, 0), cache, server).day.toString == today && server.asked.length == 1)
    }
  }

  test("a large place comes out of an extract, with its heights in tiles, and opens again without a net") {
    withServer { (server, cache) =>
      val prague = Extracts.cities.find(_.holds(sketch.middle)).get
      val file = cache.resolve("extracts").resolve(prague.extract.file).nn
      Files.createDirectories(file.getParent)
      PbfSketch.write(land(), file)
      val place = at(0, 0, size = 20_000)
      val region = open(place, cache, server)
      assert(server.asked.isEmpty && houses(region) == 2500 && region.heights.isInstanceOf[TiledHeights] && Math.abs(region.heights.land(7000, -9000) - 10) < 0.1)
      val again = withoutNet(new RegionOpener(RegionStore.of(place, cache), _, _ => ()).open())
      assert(houses(again) == 2500 && again.heights.land(-9000, 3000) == region.heights.land(-9000, 3000))
      assert(filesOf(region.store.folder).length < 150)
    }
  }

  test("a place without a thing on the map is the sea where the heights are 0 all over, and dry land where they are not") {
    for ((height, isSea) <- ArraySeq((0, true), (2, false))) Using.resource(new SketchServer(new MapSketch(sketch.middle).map, height)) { server =>
      withCache { cache =>
        val region = open(at(0, 0), cache, server)
        assert(region.cells.cells.forall(region.isOpenSea(_) == isSea), s"$height m")
      }
    }
  }

  test("each cell has the customs of the land where it lies itself") {
    val place = Place.around("place", sketch.middle, 40_000)
    val region = new OsmRegion(place, RegionStore.of(place, Files.createTempDirectory("maps").nn), MapSketch.ground)
    val north = region.cell(WorldCell(0, -39, RegionCell.side)).place.nn
    assert(Math.abs(north.latitudeDegrees - 50.225) < 0.002 && Math.abs(north.longitudeDegrees - 14.4535) < 0.002)
  }

  test("the land around is asked for once for places near each other, and anew after a refresh") {
    withServer { (server, cache) =>
      def around(region: OsmRegion): Unit = Using.resource(server.client)(new LandSources(region.store, _, _ => ()).land)

      around(open(at(0, 0), cache, server))
      around(open(at(700, -500), cache, server))
      assert(server.askedOfLand.length == 1)
      around(open(at(5000, 0), cache, server))
      assert(server.askedOfLand.length == 2)
      for (file <- filesOf(cache.resolve("fetched").resolve("land"))) Files.move(file, file.resolveSibling(file.getFileName.toString.replace(today, "2024-02-29")))
      around(refresh(at(0, 0), cache, server))
      assert(server.askedOfLand.length == 3)
    }
  }

  test("a new place up to 4 km is one question wherever it lies, one of 5 km four, and little more is asked for than it needs") {
    val random = new Random(1)
    for (size <- ArraySeq(2000.0, 3000.0, 4000.0, 5000.0)) {
      val shares = for (_ <- 0 until 300) yield {
        val place = Place.around("place", GeoPoint.ofDegrees(random.nextDouble() * 150 - 75, random.nextDouble() * 359 - 179.5), size)
        val needed = MapSources.boxesOf(place)
        val asked = needed.flatMap(GeoSquares.missing(_, ArraySeq.empty))
        assert(asked.length <= (if (size > 4000) 4 else 1))
        assert(needed.forall(box => asked.foldLeft(ArraySeq(box))(GeoSquares.without).isEmpty))
        areaOf(asked) / areaOf(needed)
      }
      assert(shares.sum / shares.length < 1.7 && shares.max < 2.6, s"$size m: ${shares.sum / shares.length}, ${shares.max}")
    }
  }

  test("at the 180th meridian and by the poles a place is asked for whole") {
    for ((latitude, longitude, questions) <- ArraySeq((-16.8, 180.0, 2), (-16.8, -179.995, 2), (84.9, 10.0, 1), (-84.9, -120.0, 1), (0.0, 0.0, 1))) {
      val needed = MapSources.boxesOf(Place.around("place", GeoPoint.ofDegrees(latitude, longitude), 2000))
      val asked = needed.flatMap(GeoSquares.missing(_, ArraySeq.empty))
      assert(asked.length == questions && needed.forall(box => asked.foldLeft(ArraySeq(box))(GeoSquares.without).isEmpty), s"$latitude, $longitude")
      assert(needed.flatMap(GeoSquares.missing(_, asked)).isEmpty)
    }
  }

  private def areaOf(boxes: ArraySeq[GeoBox]): Double = boxes.map(box => (box.north - box.south) * (box.east - box.west)).sum

  private def filesOf(folder: Path): Vector[Path] = Using.resource(Files.walk(folder).nn)(_.iterator.nn.asScala.toVector).filter(Files.isRegularFile(_)).sorted(using Ordering.by(_.toString))
}
