package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Dot, HdrPicture, HdrTestPixels, LineColor, TestDots}
import me.kright.prostor.loading.{HeldExecutor, LoadedModel}
import me.kright.prostor.model.*
import me.kright.prostor.tone.PictureMips
import me.kright.prostor.scene.LodByError
import me.kright.prostor.vulkan.*

import java.nio.file.Path
import java.util.concurrent.{Executor, ForkJoinPool, RejectedExecutionException}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.{Random, Using}

/** programs whose settings change while frames go on */
class AppSettingsChangeSuite extends ProstorAppTests {
  private val plain = AppSettings(samples = 1)
  private val packed = VulkanFormat.B10G11R11Float
  private lazy val carFile = TestCarFile.write(Path.of("target", "models", "settings.gltf"))

  private def runningApp(card: VulkanPhysicalDevice, executor: Executor = ForkJoinPool.commonPool, isAtOnce: Boolean = false, start: AppSettings = AppSettings(),
                         needs: VulkanNeeds = VulkanNeeds(), width: Int = 160, height: Int = 90): ProstorApp =
    headlessApp(card, run = new HeadlessRun(Int.MaxValue, loadsAtOnce = isAtOnce), executor = executor, start = start, needs = needs, width = width, height = height)

  /** A car of a scene with paint on a wall behind it, a pass of the program over them, glass before all, lines, and a mirror with mips that is like the
   * picture; nothing of the app is kept but the app. */
  private final class Program(app: ProstorApp) {
    import app.given
    val pass: TestDots = app.scope(new TestDots(app.glsl))
    val car: LoadedModel = app.load(carFile)
    app.scene.move(car.root, Pga3dTranslator.addVector(Pga3dVector(0, -0.75, 6)).toMotor)
    private val glass = Material("glass", baseColor = LinearColor(0.5, 0.5, 0.5), transmission = 1)
    val pane: LoadedModel = app.build("pane")(Model(SolidMesh.box("pane", Pga3dAABB(Pga3dPoint(-1, -9, 3), Pga3dPoint(9, 9, 3.1))), glass))
    val paint: LoadedModel = app.build("paint") {
      val wall = MeshPart(SolidMesh.box("wall", Pga3dAABB(Pga3dPoint(-9, -9, 9), Pga3dPoint(9, 9, 10))), Material("wall", roughness = 0.8))
      val paint = Material("paint", MaterialState.Marking(), baseColor = LinearColor(0.9, 0.1, 0.1), opacity = 0.9)
      new Model(Node("street", Placement.id, ArraySeq(wall, MeshPart(SolidMesh.box("paint", Pga3dAABB(Pga3dPoint(-3, 1, 9), Pga3dPoint(3, 2, 10))), paint)), ArraySeq.empty), ArraySeq.empty)
    }
    private val mips = app.scope(new PictureMips(app.glsl))
    private var mirror: HdrPicture | Null = null
    app.scope.onClose(if (mirror != null) mirror.nn.close())
    private var hasDrawn = false
    private val dots = {
      val random = new Random(3)
      ArraySeq.fill(20)(Dot(Pga3dPoint(random.between(-3.0, 3.0), random.between(-1.5, 1.5), random.between(4.0, 8.0)), radius = 4, Dot.gray(random.between(1e3, 3e4))))
    }

    def isLoaded: Boolean = car.isLoaded && pane.isLoaded && paint.isLoaded

    /** no frame compiles anything but the first one; what is made beside a frame is not of it */
    def turn(): Unit = {
      assert(app.nextFrame())
      val made = if (hasDrawn && isLoaded && !app.isChanging) pipelineCount else -1
      val viewpoint = app.look(Pga3dMotor.id)
      app.lines.hidden = 0.3
      app.lines.add(Pga3dPoint(-2, -1, 5), Pga3dPoint(2, 1, 7), LineColor.yellow, width = 3)
      app.draw(viewpoint) { list =>
        pass.draw(list, app.picture, app.picture.kept, viewpoint, dots)
        val into = mirrorOf(app.picture)
        into.exposure = app.exposure
        list.render(into.cleared)(_ => ())
        pass.draw(list, into, into.kept, viewpoint, dots)
        into.resolve(list)
        mips.fill(list, into.resolved)
      }
      assert(made < 0 || pipelineCount == made, app.settings)
      hasDrawn = true
    }

    def drawn: Seq[Seq[Byte]] = {
      val smaller = mirror.nn.resolved.view(mips = 2 to 2)
      Seq(HdrTestPixels.of(app.picture).stored.toSeq, shownBy(app).bytes.toSeq, VulkanTestPictures.read(smaller).toSeq)
    }

    private def pipelineCount: Int = app.device.lifetimes.live.collect { case program: VulkanProgram => program.pipelines.size }.sum

    private def mirrorOf(picture: HdrPicture): HdrPicture = {
      val before = mirror
      if (before != null && before.formats == picture.formats && before.width == picture.width) before
      else {
        if (before != null) before.close()
        val made = new HdrPicture("mirror", picture.width, picture.height, samples = picture.samples, colorFormat = picture.colorFormat, mips = true)
        mirror = made
        made
      }
    }
  }

  private def isDrawnBy(app: ProstorApp, settings: AppSettings): Boolean =
    app.picture.samples == settings.samples && app.picture.colorFormat == settings.color && app.canvas.images.scale == settings.scale && app.canvas.images.border == settings.border

  private def isChosenBy(app: ProstorApp, pixels: Double, band: Double): Boolean = {
    val lods = app.lodByError.nn
    lods.pixels == pixels && lods.band == band
  }

  private def turnUntilChanged(app: ProstorApp, program: Program): Unit = {
    val end = System.nanoTime() + 60_000_000_000L
    while (app.isChanging) {
      assert(System.nanoTime() < end)
      program.turn()
    }
  }

  private def free(app: ProstorApp): Unit = {
    import app.given
    app.device.queue.flush().await()
    app.device.lifetimes.collect()
  }

  private def kindsOn(card: VulkanPhysicalDevice): ArraySeq[AppSettings] = {
    val limits = new AppLimits(card)
    for (color <- limits.colors; samples <- limits.samples(color); (scale, border) <- ArraySeq((1.0, 0), (1.0, 16), (0.75, 0))) yield AppSettings(samples, color, scale, border)
  }

  private val drawnFresh = mutable.HashMap[VulkanPhysicalDevice, Map[AppSettings, Seq[Seq[Byte]]]]()

  /** what each of [[kindsOn]] draws in a run of its own that began so */
  private def freshOn(card: VulkanPhysicalDevice): Map[AppSettings, Seq[Seq[Byte]]] = drawnFresh.getOrElseUpdate(card, kindsOn(card).map { settings =>
    settings -> Using.resource(runningApp(card, isAtOnce = true, start = settings)) { app =>
      val program = new Program(app)
      program.turn()
      assert(isDrawnBy(app, settings))
      program.drawn
    }
  }.toMap)

  for (isAtOnce <- Seq(true, false)) cardTest(
    s"settings go there and back ${if (isAtOnce) "at once" else "while frames go on"}: a scene with markings, a pass of the program, lines and mips are bit for bit those of a run that began so, and no frame compiles") { card =>
    val kinds = kindsOn(card)
    val fresh = freshOn(card)
    assert(fresh.values.toSet.size == kinds.size, "each of them changes the picture")

    Using.resource(runningApp(card, isAtOnce = isAtOnce)) { app =>
      val program = new Program(app)
      while (!program.isLoaded) program.turn()
      for (settings <- kinds ++ new Random(1).shuffle(kinds)) {
        app.settings = settings
        if (isAtOnce) program.turn() else turnUntilChanged(app, program)
        assert(isDrawnBy(app, settings) && !app.isChanging)
        assert(program.drawn == fresh(settings), settings)
        program.turn()
        assert(program.drawn == fresh(settings), settings)
      }
    }
  }

  cardTest("until what they need is made frames are drawn by the settings before, by all of them; then all change in one nextFrame") { card =>
    val executor = new HeldExecutor
    Using.resource(runningApp(card, executor)) { app =>
      emptyTurn(app)
      val (first, next) = (app.picture, AppSettings(samples = 1, packed, scale = 0.5, vsync = false, lodPixels = 3, lodBand = 0))
      app.settings = app.settings.copy(samples = 1, color = packed)
      app.settings = app.settings.copy(scale = 0.5, vsync = false, lodPixels = 3, lodBand = 0)
      for (_ <- 0 until 3) {
        emptyTurn(app)
        assert(app.isChanging && app.settings == next && (app.picture eq first) && executor.held.size == 1)
      }
      executor.runAll()
      assert((app.picture eq first) && !first.color.isClosed && isChosenBy(app, pixels = 1, band = 0.01))
      assert(app.nextFrame())
      assert(!app.isChanging && app.settings == next && isDrawnBy(app, next) && isChosenBy(app, pixels = 3, band = 0))
      assert(app.width == 80 && app.canvas.shown(0).info.width == 160)
      app.draw(app.look(Pga3dMotor.id))
      assert(first.color.isClosed)
    }
  }

  cardTest("of several settings asked for in a row the last are drawn; to ask for those before takes the change back; nothing of the others is left") { card =>
    val executor = new HeldExecutor
    Using.resource(runningApp(card, executor)) { app =>
      emptyTurn(app)
      val before = app.settings
      for (settings <- Seq(plain, plain.copy(scale = 0.5), plain.copy(color = packed))) {
        app.settings = settings
        emptyTurn(app)
      }
      assert(executor.held.size == 1)
      executor.runAll()
      emptyTurn(app)
      assert(app.isChanging && isDrawnBy(app, before) && executor.held.size == 1)
      executor.runAll()
      emptyTurn(app)
      assert(!app.isChanging && isDrawnBy(app, plain.copy(color = packed)))

      val images = app.canvas.images
      app.settings = before
      emptyTurn(app)
      app.settings = plain.copy(color = packed)
      assert(!app.isChanging)
      executor.runAll()
      for (_ <- 0 until 3) emptyTurn(app)
      assert((app.canvas.images eq images) && executor.held.isEmpty)
      free(app)
      val pictures = app.device.lifetimes.live.count(_.label == "main/depth")
      assert(pictures == 1, app.device.lifetimes.live.map(_.label))
    }
  }

  cardTest("what needs nothing new is there in the next frame, without the executor") { card =>
    val executor = new HeldExecutor
    Using.resource(runningApp(card, executor)) { app =>
      emptyTurn(app)
      val images = app.canvas.images
      app.settings = app.settings.copy(vsync = false, lodPixels = 4, lodBand = 0)
      assert(app.isChanging)
      emptyTurn(app)
      assert(!app.isChanging && executor.held.isEmpty && (app.canvas.images eq images) && isChosenBy(app, pixels = 4, band = 0))
    }
  }

  cardTest("refused by name where they are asked for, and nothing changes: samples and a format the card has not, a rule for LODs that is not of the app") { card =>
    Using.resource(headlessApp(card)) { app =>
      val before = app.settings
      for ((wrong, name) <- Seq((before.copy(samples = 3), "3 samples"), (before.copy(color = VulkanFormat.Rgba8), "color Rgba8"), (before.copy(scale = 9), "9.0 pixels"))) {
        assert(intercept[IllegalArgumentException](app.settings = wrong).getMessage.contains(name))
        assert(app.settings == before && !app.isChanging)
      }
    }
    assert(intercept[IllegalArgumentException](headlessApp(card, start = AppSettings(samples = 3))).getMessage.contains("3 samples"))
    Using.resource(new ProstorApp("test", 16, 16, new HeadlessRun(3), lods = new LodByError(2), validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      for (wrong <- Seq(AppSettings(lodPixels = 2), AppSettings(lodBand = 0)))
        assert(intercept[IllegalArgumentException](app.settings = wrong).getMessage.contains("a rule for LODs of its own"))
      app.settings = plain
      emptyTurn(app)
      assert(isDrawnBy(app, plain))
    }
  }

  cardTest("without memory for another picture the one before goes on and the program is told why; what fits is taken after that") { card =>
    val needs = VulkanNeeds(stagingBytes = 1 << 20, heapBytes = 64L << 20)
    Using.resource(runningApp(card, isAtOnce = true, start = plain, needs = needs, width = 1280, height = 720)) { app =>
      emptyTurn(app)
      val images = app.canvas.images
      val alive = app.device.lifetimes.live.size
      app.settings = plain.copy(scale = 2)
      emptyTurn(app)
      assert(app.settings == plain && !app.isChanging && (app.canvas.images eq images) && app.device.lifetimes.live.size == alive)
      assert(app.settingsFailure.nn.getMessage.contains("VK_ERROR_OUT_OF_DEVICE_MEMORY"))
      emptyTurn(app)

      app.settings = plain.copy(scale = 0.5)
      assert(app.settingsFailure == null)
      emptyTurn(app)
      assert(isDrawnBy(app, plain.copy(scale = 0.5)) && app.settingsFailure == null)
    }
  }

  cardTest("an executor that takes no work is a reason too") { card =>
    Using.resource(runningApp(card, executor = _ => throw new RejectedExecutionException("closed"))) { app =>
      emptyTurn(app)
      app.settings = plain
      emptyTurn(app)
      assert(app.settings == AppSettings() && app.settingsFailure.nn.getMessage == "closed")
    }
  }

  cardTest("a scene that is first asked for when a change is made and not yet taken is drawn after it") { card =>
    val executor = new HeldExecutor
    Using.resource(runningApp(card, executor)) { app =>
      emptyTurn(app)
      app.settings = plain
      emptyTurn(app)
      executor.runAll()
      app.scene
      emptyTurn(app)
      assert(isDrawnBy(app, plain))
    }
  }

  cardTest("a picture kept over a change is refused by name") { card =>
    Using.resource(headlessApp(card, frames = 10)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      emptyTurn(app)
      val kept = app.picture
      app.settings = plain
      app.nextFrame()
      val viewpoint = app.look(Pga3dMotor.id)
      val refused = intercept[IllegalStateException](app.draw(viewpoint)(pass.draw(_, kept, kept.kept, viewpoint, ArraySeq(Dot(ProstorAppTests.straightAhead, 5, Dot.gray(1))))))
      assert(refused.getMessage.contains("main/") && refused.getMessage.contains("closed"))
      emptyTurn(app)
    }
  }

  cardTest("a hundred changes while frames go on leave no memory behind") { card =>
    Using.resource(runningApp(card)) { app =>
      import app.given
      val program = new Program(app)
      val kinds = kindsOn(card)

      def goThrough(count: Int): (countBytesWaiting: (Int, Long, Int), ofLists: Long) = {
        for (i <- 0 until count) {
          app.settings = kinds(i % kinds.size)
          turnUntilChanged(app, program)
        }
        free(app)
        val live = app.device.lifetimes.live
        val bytes = live.map(_.allocatedBytes).sum
        ((live.size, bytes, app.device.lifetimes.waitingCount), app.device.allocator.heaps.map(_.ownBytes).sum - bytes)
      }

      while (!program.isLoaded) program.turn()
      // a scene has as many sets of buffers as there were frames on the way at once, so now there are two; llvmpipe reads no times while the gate holds
      free(app)
      Using.resource(new VulkanTestGate)(_.holding(for (_ <- 0 until app.frames.inFlight) program.turn()))
      val before = goThrough(kinds.size)
      val after = goThrough(100 / kinds.size * kinds.size + kinds.size)
      assert(after.countBytesWaiting == before.countBytesWaiting && after.ofLists - before.ofLists < 100 * 4096, s"$after after $before")
    }
  }

  cardTest("an app is closed while a change is under way: one that has not begun, one that is running, one that is made") { card =>
    val executor = new HeldExecutor
    for (state <- 0 until 3) {
      val app = runningApp(card, executor)
      emptyTurn(app)
      app.scene
      app.settings = AppSettings(samples = 1, packed, scale = 0.5)
      emptyTurn(app)
      val running = if (state > 0) executor.begin() else null
      if (state == 2) running.nn.join()
      app.close()
      if (running != null) running.join()
      executor.runAll()
    }
  }
}
