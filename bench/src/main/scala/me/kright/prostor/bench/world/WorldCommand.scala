package me.kright.prostor.bench.world

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.bench.{BenchDevice, BenchOptions, BenchSky}
import me.kright.prostor.engine.*
import me.kright.prostor.view.{Displays, Exposure}
import me.kright.prostor.sky.Planet
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.vulkan.VulkanNeeds

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using
import scala.util.control.NonFatal

/** Goes through a world that is larger than the memory it is given, and says how that looks. */
final class WorldCommand(options: BenchOptions) {
  private val map = new WorldMap(seed = 1)
  private val folder = new WorldFolder(Path.of(options("--folder")), map, println(_))
  private val budget = options.getOrElse("--budget", "3072").toLong << 20
  private val radius = options.getOrElse("--radius", "600").toDouble
  private val isByHand = options.has("--by-hand")
  private val hz = options.getOrElse("--hz", "120").toDouble

  def makeFiles(): Unit = folder.makeIfAbsent()

  /** @return whether nothing is to be told */
  def run(device: BenchDevice): Boolean = {
    makeFiles()
    println(f"${device.name}; ${map.tiles.size} tiles, ${map.lampCount} lamps, ${folder.bytes / 1e9}%.1f GB of files; ${if (isByHand) f"whole models within $radius%.0f m" else "streamed"}; ${budget >> 20} MB" +
      (if (options.has("--unheld")) ", not held to them" else ""))
    val runs = if (options.scenes.isEmpty) WorldRun.all else ArraySeq.from(options.scenes.map(WorldRun.named))
    // each is told, whatever the others say
    runs.map(run(_, device)).forall(identity)
  }

  private def run(run: WorldRun, device: BenchDevice): Boolean = {
    println(s"\n${run.name}: ${run.shows}")
    val needs = if (options.has("--unheld")) VulkanNeeds() else VulkanNeeds(heapBytes = budget)
    val (width, height) = if (options.has("--one-display")) (1280, 800) else (7680, 1440)
    val displays = if (options.has("--one-display")) Displays.single(fovY = 0.9, aspect = 1.6) else Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.6)
    try Using.resource(new CloseableScope) { scope =>
      val app = scope(new ProstorApp(run.name, width, height, new HeadlessRun(Int.MaxValue, dt = 1 / hz, loadsAtOnce = false),
        environment = BenchSky(height = 0.12, aside = 0.6, planet = Planet.earth.hazy(visibility = 20_000)),
        startWith = _.nearest(AppSettings()), needs = needs, card = _.devices.find(_.name.contains(device.card)).orNull, cache = folder.prepared, cacheBytes = WorldFolder.mostBytes,
        sceneLimits = _ => if (isByHand) null else WorldCommand.limits))
      app.exposure = Exposure.ofEv100(12)
      val holder: WorldHolder = if (isByHand) new TilesByHand(app, map, folder, radius) else new TilesStreamed(app, map, folder)
      val loop = new WorldLoop(app, map, holder, displays, hz, options.has("--spoil"))
      loop.settle(run, mostSeconds = 120)
      val (verdict, memory) = loop.go(run)
      if (options.has("--png")) app.savePng(options.folder.resolve(s"world-${run.name}.png"))
      new RunReport(verdict, memory, holder.failures, budget).tell(println(_))
    } catch {
      case NonFatal(e) =>
        println(s"  BROKEN: the program ended by ${e.getClass.getSimpleName}: ${TilesByHand.rootOf(e)}")
        false
    }
  }
}


private object WorldCommand {
  /** for 3 GB on three displays, as `docs/worlds.md` parts them */
  private val limits = SceneLimits(geometryBytes = 500L << 20, imageBytes = 1300L << 20, objects = 200_000, materials = 10_000)
}
