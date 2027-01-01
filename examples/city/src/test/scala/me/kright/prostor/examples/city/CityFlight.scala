package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppEye, HeadlessRun, ProstorApp}
import me.kright.prostor.model.WorldCell
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.*
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.scenery.{LoopTime, MadeCity, Scenery, SceneryLayer, ScenerySky, TimedLayer}
import me.kright.prostor.vulkan.VulkanDevice

import java.nio.file.Path
import java.util.concurrent.atomic.LongAdder
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** How a city streams: from its start, on a flight over it at 200 m/s, after a jump. No window, in the pace of 60 frames a second, 2560 × 1440.
 *
 * `made=32000 houses=75`, a city by numbers, or `at=prague size=2000`; `png=folder`; `card=6`, as if the card had no more GB */
@main def measureCity(options: String*): Unit = {
  val words = options.map(_.split("=", 2)).map(word => word(0) -> word(1)).toMap
  val made = words.get("made")
  val source: Region = if (made.nonEmpty) MadeCity(made.get.toDouble, words.getOrElse("houses", "75").toInt)
  else OsmRegion.open(Place.read(words.getOrElse("at", "prague"), words.getOrElse("size", "2000").toDouble), UserFolders.ofEngine.cache.resolve("osm"), println(_))
  val sky = new ScenerySky(GeoPoint.ofDegrees(50, 14), startHour = 10.5, cloudCover = 0.25)
  val timed = new TimedRegion(source)
  val layers = SceneryLayer.usual(source).map(new TimedLayer(_))
  // six tenths of a card, as `Scenery.limits` has it
  val limits: VulkanDevice => SceneLimits = words.get("card").fold(Scenery.limits)(gigabytes => _ => Scenery.limitsWithin(SceneLimits(geometryBytes = 1 << 20, imageBytes = (gigabytes.toDouble * 0.6e9).toLong)))
  val run = new HeadlessRun(frames = Int.MaxValue, loadsAtOnce = false)
  Using.resource(new ProstorApp("City flight", 2560, 1440, run, environment = sky.environment, types = Scenery.types, sceneLimits = limits)) { app =>
    new CityFlight(app, timed, sky, layers, words.get("png").fold[Path | Null](null)(Path.of(_))).fly()
  }
}

private val planNs, planCount = new LongAdder

private final class TimedRegion(source: Region) extends Region {
  export source.{attribution, cells, heights, key, middle}

  override def cell(at: WorldCell): RegionCell = {
    val from = System.nanoTime()
    try source.cell(at) finally {
      planNs.add(System.nanoTime() - from)
      planCount.increment()
    }
  }

  override def isOpenSea(within: WorldCell): Boolean = source.isOpenSea(within)
  override def groundMap(square: WorldCell, along: Int): GroundMap = source.groundMap(square, along)
  override def overview(of: WorldCell): RegionOverview | Null = source.overview(of)
}

final class CityFlight(app: ProstorApp, region: Region, sky: ScenerySky, layers: ArraySeq[TimedLayer], pictures: Path | Null) {
  private val eye = new AppEye(app)
  private val tally = new FrameTally(app)
  private var hasMirror = true
  private var nextNs = System.nanoTime()

  def fly(): Unit = {
    while (!app.isWorldReady) {
      app.nextFrame()
      app.draw(app.look(CityEye(Pga3dPoint(0, 500, 0), 0, 0).pose))
    }
    val began = System.nanoTime()
    val world = new Scenery(app, region, layers)
    world.hour = sky.hour
    def counts: String = s"${world.cells.forms.map(world.cells.count).mkString(", ")} cells of each form"
    val half = -region.cells.west
    println(f"${region.cells.columns} x ${region.cells.rows} cells; the world is begun in ${ms(began)}%.0f ms")

    def turn(place: Pga3dPoint, way: Pga3dVector, pitch: Double): Unit = {
      while (System.nanoTime() < nextNs) Thread.onSpinWait()
      nextNs = Math.max(nextNs + 16_666_667L, System.nanoTime() - 16_666_667L)
      app.nextFrame()
      val from = LoopTime.now
      eye.light = sky.light
      eye.follow()
      val angles = me.kright.prostor.model.Placement.anglesOf(way)
      val view = app.look(CityEye(place, angles.yaw, pitch).pose, fovY = 0.8).copy(forecast = way)
      val looked = System.nanoTime()
      world.follow(view)
      val streamed = System.nanoTime()
      if (!hasMirror) app.scene.mirrors.level.height = Double.NaN
      app.draw(view)
      val took = LoopTime.now - from
      tally.add(took)
      if (took.ms > 16) println(f"      late, at ${System.currentTimeMillis}: $took; look ${looked * 1e-6 - from.ms}%.1f cells ${(streamed - looked) * 1e-6}%.1f draw ${ms(streamed)}%.1f")
    }

    def stay(name: String, place: Pga3dPoint, way: Pga3dVector, pitch: Double): Unit = {
      val from = System.nanoTime()
      tally.clear()
      var shares = ArraySeq(0.1, 0.5, 0.99)
      for (_ <- 0 until 3) turn(place, way * 1e-9, pitch)
      while (!world.isSettled) {
        turn(place, way * 1e-9, pitch)
        while (shares.nonEmpty && world.cells.shareOfAll >= shares.head) {
          println(f"  $name: ${shares.head * 100}%.0f %% of the cells are there after ${ms(from) / 1000}%.1f s")
          shares = shares.tail
        }
      }
      println(f"  $name: all is there after ${ms(from) / 1000}%.1f s; ${counts}")
      tell(name)
      tally.clear()
      for (_ <- 0 until 120) turn(place, way * 1e-9, pitch)
      tell(s"$name, at rest")
      picture(name)
    }

    def at(x: Double, over: Double, z: Double): Pga3dPoint = Pga3dPoint(x, world.land.height(x, z) + over, z)

    val east = Pga3dVector(1, 0, 0)
    val views = new CityViews(region)
    val river = views.named("river").nn
    stay("river", river.place, river.forward, river.pitch)
    hasMirror = false
    stay("river without its mirror", river.place, river.forward, river.pitch)
    hasMirror = true
    stay("start", at(-half * 0.5, 300, 0), east, pitch = -0.35)
    tally.clear()
    val seconds = Math.min(30, half / 200)
    for (i <- 0 until (seconds * 60).toInt) {
      turn(at(-half * 0.5 + i * 200.0 / 60, 200, 0), east * 200, pitch = -0.25)
      if (i % 300 == 200) picture(s"flight-$i")
    }
    tell("200 m/s")
    println(s"  ${counts}")
    stay("jump", at(half * 0.6, 300, half * 0.6), Pga3dVector(-1, 0, -1), pitch = -0.35)
    stay("whole", at(half * 0.3, Math.min(6000, half), half * 0.9), Pga3dVector(0, 0, -1), pitch = -0.7)
    println(app.counts.toString.linesIterator.take(8).mkString("\n"))
    val heap = app.device.allocator.heaps.filter(_.deviceLocal).maxBy(_.bytes)
    val geometry = app.scene.geometry
    println(s"reach ${world.reach}, coarser ${world.cells.coarser}, all of it ${app.world.coarser}")
    println(f"card ${heap.usedBytes / 1e6}%.0f MB, geometry taken ${geometry.taken}, objects ${app.scene.objectsTaken}, materials ${app.scene.materialsTaken}")
    System.gc()
    val runtime = Runtime.getRuntime.nn
    println(f"heap ${(runtime.totalMemory - runtime.freeMemory) / 1e6}%.0f MB")
    layers.foreach(layer => println(layer.told))
    println(f"plans ${planNs.sum * 1e-6 / Math.max(1, planCount.sum)}%.1f ms x ${planCount.sum}")
    val closing = System.nanoTime()
    world.close()
    println(f"closed in ${ms(closing)}%.0f ms")
  }

  private def ms(from: Long): Double = (System.nanoTime() - from) * 1e-6

  private def tell(name: String): Unit = println(f"  $name: loop ${FrameTally.spread(tally.loopMs)}, ${tally.loopMs.count(_ > 16.6)} of ${tally.loopMs.length} over 16.6; of a core ${FrameTally.spread(tally.coreMs)}; card ${FrameTally.spread(tally.cardMs)}")

  private def picture(name: String): Unit = if (pictures != null) app.savePng(pictures.resolve(s"$name.png"))
}
