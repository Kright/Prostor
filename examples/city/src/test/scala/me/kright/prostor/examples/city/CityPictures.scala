package me.kright.prostor.examples.city

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{HeadlessRun, ProstorApp}
import me.kright.prostor.importer.{ImportSettings, TestFolders}
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{InventedTowns, OsmRegion, Place, Places, RegionStore}
import me.kright.prostor.region.{DataHash, GeoPoint, Region}
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.scenery.green.{CarShape, CityTree, StreetThing}
import me.kright.prostor.scenery.{MadeCity, Scenery, SceneryLand, SceneryLayer, ScenerySky}
import me.kright.prostor.vulkan.VulkanFeature

import java.nio.file.{Files, Path, StandardCopyOption}
import java.security.MessageDigest
import java.util.concurrent.{CompletableFuture, ForkJoinPool}
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import scala.jdk.StreamConverters.*
import scala.util.Using

/** What the demo draws of some places, for `tools/city-pictures`: `to=<folder>`, and `against=<folder>` of an earlier run, whose copy of the maps is taken then. It asks no server.
 *
 * It ends with 0 if all is as in the other, with 1 if something is another one, and with 2 if it could not be drawn. */
@main def compareCity(options: String*): Unit = {
  val words = options.map(_.split("=", 2)).map(word => word(0) -> Path.of(word(1)).nn).toMap
  val against = words.get("against").orNull
  val pictures = new CityPictures(words("to"), against)
  val isAsBefore = try {
    pictures.draw()
    against == null || pictures.compare(against)
  } catch {
    case e: Throwable =>
      e.printStackTrace()
      sys.exit(2)
  }
  sys.exit(if (isAsBefore) 0 else 1)
}


final class CityPictures(to: Path, against: Path | Null) {
  import CityPictures.*

  private val began = System.nanoTime()
  private val osm = to.resolve("osm").nn
  private val hashes = mutable.LinkedHashMap[String, String]()

  def draw(): Unit = {
    if (Files.exists(to)) {
      if (!Files.exists(to.resolve(list))) throw new IllegalArgumentException(s"$to is no folder of an earlier run, and is not deleted")
      TestFolders.delete(to)
    }
    Files.createDirectories(osm)
    Files.createFile(to.resolve(list))
    val town = Place.around("town", GeoPoint.ofDegrees(50, 14), 2000)
    val source: Region = InventedTowns.town().region(town, osm)
    val models = Files.createTempDirectory("prostor-city-pictures").nn
    try {
      val known = ArraySeq((town, source)) ++ real.map(place => (place, open(place)))
      for ((place, city) <- known) hash(place.name, city)
      hash("made", MadeCity(side = 2000))
      for (cache <- ArraySeq("empty", "full"); (place, city) <- known if drawn.contains(place.name)) draw(s"${place.name}/$cache", city, place, models)
    } finally TestFolders.delete(models)
    Files.write(to.resolve(list), hashes.map((name, hash) => s"$hash $name").asJava)
    ()
  }

  /** a copy of what lies on the disk, for what this version of `osm` adds goes into the folder of the run */
  private def open(place: Place): Region = {
    val from = if (against == null) UserFolders.ofEngine.cache.resolve("osm") else against.resolve("osm")
    for (of <- ArraySeq("terrain", "fetched")) if (!Files.exists(osm.resolve(of))) Files.createSymbolicLink(osm.resolve(of), UserFolders.ofEngine.cache.resolve("osm").resolve(of))
    val known = RegionStore.of(place, from)
    val folder = Files.createDirectories(new RegionStore(place, osm, known.key).folder).nn
    // blocks of walls and bridges lie in folders of their own
    val files = Using.resource(Files.walk(known.folder).nn)(_.toScala(ArraySeq)).filter(Files.isRegularFile(_))
    for (file <- files) {
      val copy = folder.resolve(known.folder.relativize(file)).nn
      Files.createDirectories(copy.getParent)
      Files.copy(file, copy, StandardCopyOption.COPY_ATTRIBUTES)
    }
    OsmRegion.open(place, osm, line => println(s"${place.name}: $line"))
  }

  private def hash(name: String, city: Region): Unit = {
    for ((what, hash) <- new CityMeshes(city).lines) hashes(s"$name/$what") = hash
    tell(s"$name, its meshes")
  }

  private def draw(name: String, city: Region, place: Place, models: Path): Unit = {
    val folder = Files.createDirectories(to.resolve(name)).nn
    val views = viewsOf(city)
    val sky = new ScenerySky(place.middle, views.head.hour)
    var program: CityProgram | Null = null
    var shown: ProstorApp | Null = null

    // before a frame: what the one before it has shown is kept, and the next view is gone to
    def lead(frame: Long): Unit = {
      requireRoom(shown.nn)
      if ((frame - 1) % framesOfView == 0) {
        val next = ((frame - 1) / framesOfView).toInt
        if (next > 0) hashes(s"$name/${views(next - 1).name}") = keep(shown.nn, folder.resolve(s"${views(next - 1).name}.png"))
        if (next < views.length) {
          program.nn.city.nn.camera.jump(views(next).eye)
          program.nn.jumpTo(views(next).hour)
        }
      }
    }

    val run = new HeadlessRun(frames = views.length * framesOfView + 1, script = (frame, _) => lead(frame))
    Using.resource(new ProstorApp("City", 1280, 720, run, environment = sky.environment, panels = true, startWith = Scenery.settings, types = Scenery.types,
      sceneLimits = _ => limits, cache = models)) { app =>
      shown = app
      app.text
      app.lights
      val made = new CityProgram(app, sky, SceneryLayer.usual, osm, CityOptions.read(Seq("view=above")), isForgiving = false)
      program = made
      prepare(app)
      made.show(city, place)
      made.fly()
    }
    tell(name)
  }

  /** What all places have, side by side: a run that loads at once makes one after the other. */
  private def prepare(app: ProstorApp): Unit = {
    val settings = ImportSettings(compress = app.device.has(VulkanFeature.TextureCompressionBc), meshlets = app.scene.geometry.hasMeshlets)
    val shared = CityTree.values.flatMap(_.sources) ++ StreetThing.values.map(_.source) ++ CarShape.values.flatMap(car => Vector(car.source, car.driven))
    val works = for (source <- ArraySeq.from(shared)) yield CompletableFuture.runAsync(() => app.modelCache.nn.prepare(source, ForkJoinPool.commonPool, settings)).nn
    works.foreach(_.join())
  }

  /** Lamps have coarser shadows on a card that others have filled. */
  private def requireRoom(app: ProstorApp): Unit = {
    val card = app.device.allocator.heaps.filter(_.deviceLocal).maxBy(_.bytes)
    if (card.budgetBytes - card.usedBytes < leastRoom)
      throw new IllegalStateException(s"other programs have filled the card: this one may take ${card.budgetBytes >> 20} MB and has ${card.usedBytes >> 20}. Shadows of lamps are coarser then, so nothing can be told: run it again later")
  }

  /** of the light and of what is shown */
  private def keep(app: ProstorApp, file: Path): String = {
    app.savePng(file)
    val digest = MessageDigest.getInstance("SHA-1").nn
    Using.resource(app.hdrPixels())(light => digest.update(light.await().asByteBuffer))
    Using.resource(app.shownPixels())(shown => digest.update(shown.await().asByteBuffer))
    DataHash.textOf(digest)
  }

  /** @return whether all is as it was; what is not is told */
  def compare(other: Path): Boolean = {
    val before = Files.readAllLines(other.resolve(list)).nn.asScala.map(_.split(" ", 2)).map(words => words(1) -> words(0)).toMap
    val changed = ArraySeq.from(hashes.keysIterator ++ before.keysIterator.filterNot(hashes.contains)).filterNot(name => before.get(name) == hashes.get(name))
    for (name <- changed) println(s"  $name ${if (!before.contains(name)) "is new" else if (!hashes.contains(name)) "is gone" else s"is another one${difference(other, name)}"}")
    println(if (changed.isEmpty) s"all ${hashes.size} as in $other" else s"${changed.size} of ${hashes.size} are not as in $other")
    changed.isEmpty
  }

  private def difference(other: Path, name: String): String = {
    val (now, before) = (to.resolve(s"$name.png"), other.resolve(s"$name.png"))
    if (!Files.exists(now) || !Files.exists(before)) return ""
    val (a, b) = (ImageIO.read(now.toFile).nn, ImageIO.read(before.toFile).nn)
    var count, most = 0
    for (y <- FastRange(a.getHeight); x <- FastRange(a.getWidth)) {
      val (one, two) = (a.getRGB(x, y), b.getRGB(x, y))
      if (one != two) count += 1
      for (byte <- FastRange(3)) most = Math.max(most, Math.abs((one >>> 8 * byte & 255) - (two >>> 8 * byte & 255)))
    }
    if (count == 0) ", by its light alone" else s": $count pixels, by up to $most of 255"
  }

  private def tell(what: String): Unit = println(f"${(System.nanoTime() - began) * 1e-9}%6.1f s  $what")
}


private object CityPictures {
  /** the eye gets used to the light, and those who drive are on their way */
  private inline val framesOfView = 12
  private val list = "hashes.txt"
  /** the same however much of the card is free, and enough for all of these places at their finest */
  private val limits = Scenery.limitsWithin(SceneLimits(geometryBytes = 600_000_000, imageBytes = 1_400_000_000))
  /** bytes, for pages of shadows that are still to come */
  private inline val leastRoom = 128L << 20
  /** those whose cells are in the cache of who has run the demo there */
  private val real = ArraySeq(Places.prague, Places.venice, Places.rothenburg, Places.manhattan, Places.suburb, Places.dubrovnik, Places.rio)
  /** of these the pictures too, of the others the meshes alone */
  private val drawn = ArraySeq("town", "prague", "venice")

  private final case class View(name: String, eye: CityEye, hour: Double)

  private def viewsOf(city: Region): ArraySeq[View] = {
    val views = new CityViews(city)
    val middle = views.middle.at(SceneryLand.of(city).surface(views.middle.x, views.middle.z))
    val beside = CityEye.looking(Pga3dPoint(middle.x + 70, middle.y + 14, middle.z + 25), middle)
    val found = for ((name, hour) <- ArraySeq("above" -> 10.5, "far" -> 17.0, "roofs" -> 10.5, "street" -> 10.5, "river" -> 10.5, "river" -> 21.5, "street" -> 21.5, "roofs" -> 21.5)) yield View(s"$name-$hour", views.named(name).nn, hour)
    // a place without a river has the roofs for it
    (found :+ View("middle-10.5", beside, 10.5)).distinctBy(view => (view.eye, view.hour))
  }
}
