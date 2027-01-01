package me.kright.prostor.examples.city

import me.kright.prostor.engine.{AppQuality, AppSettings, ProstorApp}
import me.kright.prostor.loading.PartThing
import me.kright.prostor.monitors.WindowSpread
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.region.{Region, RegionCell}
import me.kright.prostor.scenery.{CellDetail, LoopTime, Scenery, SceneryLayer, SceneryLife, SceneryReach, ScenerySky}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.{VulkanFrame, VulkanReport}

import org.lwjgl.glfw.GLFW

import java.nio.file.{Files, Path}
import java.util.Locale
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The program `city` as it is, full screen, led through its views by day and by night: what the loop takes of a core and the card of its time, how long the start is, how even a flight. It ends by itself.
 *
 * Options of the program, and `only=start`, `views`, `settings`, `jumps`, `flight` or `watch`, which leads nowhere and tells every 600 frames until the window is closed; by default all but that. The card is timed without `vsync`, or its clock would fall in the pauses. */
@main def measureViews(options: String*): Unit = {
  val (own, ofCity) = options.partition(_.startsWith("only="))
  val chosen = CityOptions.read(ofCity)
  val sky = new ScenerySky(chosen.place.middle, chosen.hour, chosen.day, chosen.clouds)
  val lead = new LeadLayer(own.map(_.drop(5)).headOption)
  Using.resource(new ProstorApp("City", chosen.width, chosen.height, environment = sky.environment, panels = true, inspector = true, startWith = Scenery.settings(_).copy(spread = WindowSpread.Monitor),
    types = Scenery.types, sceneLimits = Scenery.limits)) { app =>
    val program = new CityProgram(app, sky, region => SceneryLayer.usual(region) :+ lead, UserFolders.ofEngine.cache.resolve("osm"), chosen, isForgiving = true)
    lead.program = program
    program.run()
  }
}

/** Nothing to be seen: it leads the eye and tells the times. */
final class LeadLayer(only: Option[String]) extends SceneryLayer {
  var program: CityProgram | Null = null

  override def key: String = ""

  override def things(plan: RegionCell, detail: CellDetail): ArraySeq[PartThing] = ArraySeq.empty

  override def life(app: ProstorApp, region: Region): SceneryLife = new Lead(app, program.nn, part => only.fold(part != "watch")(_ == part))
}

/** @param settle frames after all has come, before it is timed */
private final case class Step(name: String, frames: Int, begin: () => Unit, settle: Int = 90, told: Boolean = true)

private final class Lead(app: ProstorApp, program: CityProgram, has: String => Boolean) extends SceneryLife {
  private val usual = app.settings
  private val tally = new FrameTally(app)
  private lazy val began = shown.scenery.reach
  private var last = LoopTime.now
  private var left = -1
  private var waiting, waited = 0
  private var isSeen, hasCells, isSettled = false
  private var toldNs, cellsNs = 0L
  private lazy val steps: Iterator[Step] = (views ++ settings ++ jumps ++ flight).iterator ++ watch
  private var now: Step | Null = null

  private def shown: ShownCity = program.city.nn

  private def look(view: String, hour: Double, settings: AppSettings = usual.copy(vsync = false)): Unit = {
    app.settings = settings
    shown.camera.secondsToTour = Double.PositiveInfinity
    if (view == "tour") shown.camera.beginTour() else shown.camera.jump(shown.views.named(view).nn)
    if (view == "tour") shown.camera.secondsToTour = 0
    program.jumpTo(hour)
  }

  private def views: Seq[Step] = if (!has("views")) Seq.empty else
    for (hour <- Seq(9.0, 21.5); view <- Seq("tour", "street", "far", "roofs", "above", "river")) yield Step(s"$view at $hour", 300, () => look(view, hour))

  /** one after another taken from the program, in the views that cost most */
  private def settings: Seq[Step] = if (!has("settings")) Seq.empty else {
    val free = usual.copy(vsync = false)
    val sun = free.light.sun.nn
    val light = AppQuality.Light.of(free)
    val all = Seq[(String, AppSettings)](
      "as it is" -> free, "scale 0.85" -> free.copy(scale = 0.85), "scale 0.7" -> free.copy(scale = 0.7), "2 samples" -> free.copy(samples = 2), "lodPixels 2" -> free.copy(lodPixels = 2),
      "sun 1024" -> free.copy(light = free.light.copy(sun = sun.copy(side = 1024))), "sun of 5 levels" -> free.copy(light = free.light.copy(sun = sun.copy(levels = 5))),
      "no sun shadows" -> free.copy(light = free.light.copy(sun = null)), "no lamp shadows" -> free.copy(light = free.light.copy(lamps = null)),
      "low" -> light, "low at scale 1" -> light.copy(scale = 1), "low at scale 0.85" -> light.copy(scale = 0.85))
    def withReach(near: Double, middle: Double): () => Unit = () => shown.scenery.reach = SceneryReach(near, middle)
    for ((view, hour) <- Seq("far" -> 9.0, "roofs" -> 9.0, "street" -> 21.5); step <-
      all.map((name, value) => Step(s"$view at $hour, $name", 200, () => look(view, hour, value))) ++
        Seq(Step(s"$view at $hour, no mirrors", 200, () => { look(view, hour); program.hasMirror = false }), Step(s"$view at $hour, no traffic", 200, () => { program.hasMirror = true; program.hasTraffic = false })) ++
        Seq((300.0, 1200.0), (150.0, 600.0)).map((near, middle) => Step(s"$view at $hour, near to $near and middle to $middle m", 200, () => { program.hasTraffic = true; withReach(near, middle)() })) ++
        Seq(Step(s"$view at $hour, those and low", 200, () => app.settings = light), Step("", 1, withReach(began.near, began.middle), told = false))) yield step
  }

  private def jumps: Seq[Step] = if (!has("jumps")) Seq.empty else
    for ((view, hour) <- Seq("street" -> 9.0, "river" -> 21.5, "tour" -> 21.5, "street" -> 21.5, "far" -> 9.0)) yield Step(s"after a jump to $view at $hour", 200, () => look(view, hour), settle = 0)

  private def flight: Seq[Step] = if (!has("flight")) Seq.empty else
    for (hour <- Seq(9.0, 21.5)) yield Step(s"a minute of the flight at $hour, with vsync", 60 * 90, () => look("tour", hour, usual), settle = 0)

  private def watch: Iterator[Step] = if (!has("watch")) Iterator.empty else Iterator.continually(Step("watched", 600, () => (), settle = 0))

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    val world = shown.scenery
    if (!isSeen && world.share > 0) { isSeen = true; start("the first houses are seen") }
    if (!isSettled) {
      count()
      val isWhole = world.cells.shareOfAll == 1 && world.homes > 0
      if (isWhole && !hasCells) { hasCells = true; start("all cells and the land around are there in some form") }
      if (hasCells && world.isSettled) { isSettled = true; start("and all as fine as it is wanted") }
      else if (System.nanoTime() - toldNs > 10_000_000_000L) {
        toldNs = System.nanoTime()
        start(s"  ${number(world.share * 100)} %, ${world.cells.forms.map(world.cells.count)} cells, homes ${number(world.homes)}, reach ${number(world.reach.near)}, $times;")
        begin()
        // what goes on coming and going is told, and timed all the same
        if (hasCells && toldNs - cellsNs > 240_000_000_000L) { isSettled = true; start("not settled four minutes after that") }
      }
      if (isWhole && cellsNs == 0) cellsNs = System.nanoTime()
      if (isSettled) { memory(); next() }
    } else {
      val step = now
      if (step == null) next()
      else if (waiting > 0) { waited += 1; if (step.settle == 0 || world.isSettled || waited > 900) waiting -= 1; if (waiting == 0) begin() }
      else {
        count()
        left -= 1
        if (left <= 0) {
          if (step.told) tell(step)
          next()
        }
      }
    }
  }

  private def begin(): Unit = {
    count()
    tally.clear()
  }

  private def next(): Unit = if (steps.hasNext) {
    val step = steps.next()
    now = step
    step.begin()
    waited = 0
    waiting = Math.max(step.settle, 1)
    left = step.frames
  } else {
    memory()
    GLFW.glfwSetWindowShouldClose(app.windows(0).window.nn.handle, true)
  }

  private def count(): Unit = {
    val time = LoopTime.now
    val turn = time - last
    last = time
    val done = tally.add(turn)
    val step = now
    if (step != null) for (frame <- done if frame.periodNs > 100_000_000 || frame.gpuNs > 60_000_000)
      println(s"  long: ${number(frame.periodNs * 1e-6)} ms, card ${number(frame.gpuNs * 1e-6)}, waited for it ${number(frame.awaitNs * 1e-6)}; this turn $turn; ${tally.periodMs.length} frames into ${step.name}; ${dear(frame)}")
  }

  /** what took most of the card */
  private def dear(frame: VulkanFrame): String =
    VulkanReport.of(frame).rows.filter(_.gpuNs > 4_000_000).map(row => s"${row.label} ${number(row.gpuNs * 1e-6)}").mkString(", ")

  private def tell(step: Step): Unit = {
    println(s"${step.name}: $times; reach ${number(shown.scenery.reach.near)}${if (shown.scenery.isSettled) "" else ", not settled"}, clock ${Lead.clock}")
    if (step.name.endsWith("9.0") || step.name.endsWith("21.5")) {
      println(app.report.linesIterator.filter(line => line.trim.nn.split(" +") match {
        case Array(_, gpu, _*) => gpu.toDoubleOption.exists(_ > 0.35)
        case _ => false
      }).map(line => s"      $line").mkString("\n"))
    }
  }

  private def times: String =
    s"card ${FrameTally.spread(tally.cardMs)}; of a core ${FrameTally.spread(tally.coreMs)}; frame ${FrameTally.spread(tally.periodMs)}, over 25 ms ${tally.periodMs.count(_ > 25)} of ${tally.periodMs.length}"

  private def start(what: String): Unit = {
    val began = ProcessHandle.current.nn.info.nn.startInstant.nn.get.nn.toEpochMilli
    println(s"$what ${number((System.currentTimeMillis - began) / 1000.0)} s after the start of the JVM")
  }

  private def memory(): Unit = {
    val heaps = app.device.allocator.heaps.map(heap => s"${number(heap.usedBytes / 1e6)} of ${number(heap.bytes / 1e6)} MB${if (heap.deviceLocal) " of the card" else ""}").mkString(", ")
    val own = Runtime.getRuntime.nn
    val system = Path.of("/proc/self/status")
    val resident = if (Files.exists(system)) Files.readString(system).linesIterator.filter(_.startsWith("VmRSS")).mkString else ""
    println(s"memory: $heaps; heap ${number((own.totalMemory - own.freeMemory) / 1e6)} MB; $resident; ${app.scene.objectsTaken} objects, ${shown.scenery.cells.forms.map(shown.scenery.cells.count)} cells")
  }

  private def number(value: Double): String = String.format(Locale.ROOT, if (value < 100) "%.1f" else "%.0f", value)

  override def close(): Unit = ()
}

private object Lead {
  /** of the card, as Linux tells it of one of AMD */
  private def clock: String = {
    val file = Path.of("/sys/class/drm/card0/device/pp_dpm_sclk")
    if (!Files.exists(file)) "–" else Files.readString(file).linesIterator.find(_.contains("*")).getOrElse("–")
  }
}
