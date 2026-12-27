package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.loading.{HeldExecutor, LoadedModel, ModelLoader}
import me.kright.prostor.model.*
import me.kright.prostor.tone.EyeTone
import me.kright.prostor.scene.{Scene, SceneLimitException, SceneLimits, SceneNode}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.vulkan.*

import java.nio.file.{Files, Path}
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, Executor, ForkJoinPool, RejectedExecutionException}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** programs with a scene, whose models come while frames go on */
class ProstorAppSceneSuite extends ProstorAppTests {
  private val folder = Path.of("target", "models")
  private lazy val carFile = TestCarFile.write(folder.resolve("car.gltf"))
  private val ahead = at(0, -0.75, 6)
  private val middle = (x = 80, y = 45)
  /** of the wheel of a car that stands `ahead` */
  private val aside = (x = 80 - 34, y = 45)

  private def at(x: Double, y: Double, z: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, y, z)).toMotor

  private def sceneApp(card: VulkanPhysicalDevice, executor: Executor = ForkJoinPool.commonPool, loadsAtOnce: Boolean = false, frames: Int = 1000,
                       placeholder: Model | Null = ModelLoader.magentaBox, environment: Environment = ClearNoon(),
                       sceneLimits: SceneLimits | Null = null): ProstorApp = {
    val app = new ProstorApp("test", 160, 90, new HeadlessRun(frames, loadsAtOnce = loadsAtOnce), environment = environment, validation = VulkanValidation.Core,
      card = sameAs(card), executor = executor, placeholder = placeholder, cache = null, sceneLimits = _ => sceneLimits)
    settled(app, executor)
  }

  private def turn(app: ProstorApp): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))(_ => ())
  }

  /** what stands there: "red", "blue", "magenta", or "sky" */
  private def seen(app: ProstorApp, at: (x: Int, y: Int)): String = {
    val pixel = app.pixel(at.x, at.y)
    val light = pixel.radiance
    if (pixel.isBackground) "sky"
    else if (light.r > 3 * light.b) "red"
    else if (light.b > 3 * light.r) "blue"
    else if (light.r > 3 * light.g) "magenta"
    else "something else"
  }

  private def refusal(app: ProstorApp): ModelException = intercept[ModelException](app.nextFrame())

  cardTest("a model that is loaded or built for one place stands there from its first frame") { card =>
    Using.resource(sceneApp(card, loadsAtOnce = true)) { app =>
      app.load(carFile, Placement(ahead))
      app.build("box", Placement(at(2.5, 0, 6)))(Model(SolidMesh.box("box", ModelLoader.magentaBox.box), Material("paint", baseColor = LinearColor(0.02, 0.02, 0.8))))
      turn(app)
      assert(seen(app, middle) == "red" && seen(app, (x = 40, y = 45)) == "blue")
    }
  }

  cardTest("a model that is loaded while frames go on: a magenta box where it was moved, then the model there, and its nodes") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor)) { app =>
      val car = app.load(carFile)
      app.scene.move(car.root, ahead)
      for (_ <- 0 until 3) {
        turn(app)
        assert(seen(app, middle) == "magenta" && seen(app, aside) == "sky")
        assert(!car.isLoaded && car.model == null && car.node("wheel_fl") == null && car.notes.isEmpty)
      }

      val loading = executor.begin()
      while (loading.thread.isAlive) turn(app)
      loading.join()
      turn(app)
      assert(car.isLoaded && seen(app, middle) == "red" && seen(app, aside) == "blue")
      assert(car.model.nn.material("paint").value.baseColor.r == 0.8)
      assert(car.notes.exists(_.contains("TEST_ignored")))

      val wheel = car.node("wheel_fl")
      assert(wheel != null && (car.node("wheel_fl") eq wheel))
      app.scene.move(wheel.nn, at(2.5, 50, 0))
      turn(app)
      assert(seen(app, aside) == "sky" && seen(app, middle) == "red")
      app.scene.move(car.node("body").nn, at(0, 50, 0))
      turn(app)
      assert(seen(app, middle) == "sky", "no placeholder inside the model")
    }
  }

  cardTest("a part is turned from its place of rest, by each angle as it is told, and before the model is there nothing happens") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor)) { app =>
      val car = app.load(carFile)
      car.turn("wheel_fl", yaw = 1)
      val loading = executor.begin()
      while (loading.thread.isAlive) turn(app)
      loading.join()
      turn(app)

      val wheel = car.node("wheel_fl").nn
      val rest = wheel.places(0)
      def turned(yaw: Double = 0, forwards: Double = 0, clockwise: Double = 0): Placement = {
        car.turn("wheel_fl", yaw, forwards, clockwise)
        wheel.places(0)
      }
      def isNear(a: Pga3dVector, b: Pga3dVector): Boolean = (a - b).norm < 1e-12

      val angle = 0.3
      val (sin, cos) = (Math.sin(angle), Math.cos(angle))
      assert(rest.pose.axisZ == Pga3dVector(0, 0, 1))
      assert(isNear(turned(yaw = angle).pose.axisZ, Placement.at(0, 0, 0, angle).pose.axisZ) && isNear(wheel.places(0).pose.axisZ, Pga3dVector(-sin, 0, cos)))
      assert(isNear(turned(forwards = angle).pose.axisY, Pga3dVector(0, cos, sin)))
      // x is to the left
      assert(isNear(turned(clockwise = angle).pose.axisY, Pga3dVector(-sin, cos, 0)))
      val steered = turned(yaw = angle, forwards = 100)
      assert(isNear(steered.pose.axisX, Pga3dVector(cos, 0, sin)) && (steered.pose.origin - rest.pose.origin).norm < 1e-12 && steered.scale == rest.scale)
      assert(turned() == rest)
      car.turn("wheel_fl", Placement.turn(yaw = angle, pitch = 0.5, bank = -0.2))
      assert(wheel.places(0) == turned(yaw = angle, forwards = -0.5, clockwise = -0.2) && wheel.places(0) != rest)
      assert(intercept[NoSuchElementException](car.turn("wheel")).getMessage.nn.contains("wheel_fl"))
    }
  }

  cardTest("a thing with bones is bent once it is there, and is drawn until another one that is loaded takes its place") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor, placeholder = null)) { app =>
      def ask(name: String, color: LinearColor): LoadedModel = {
        val made = app.build(name)(Model(SolidMesh.box(name, ModelLoader.magentaBox.box).onBone(1), Material(name, baseColor = color)))
        app.scene.move(made.root, ahead)
        made
      }
      val bones = FlatArray.from(ArraySeq(Placement.id, Placement(at(2.5, 0, 0))))
      val (red, blue) = (LinearColor(0.8, 0.02, 0.02), LinearColor(0.02, 0.02, 0.8))

      val first = ask("first", red)
      first.bend(bones)
      executor.runAll()
      turn(app)
      assert(first.isLoaded && seen(app, middle) == "red" && seen(app, aside) == "sky", "a pose from before is not kept")
      first.bend(bones)
      turn(app)
      assert(seen(app, middle) == "sky" && seen(app, aside) == "red")

      val second = ask("second", blue)
      for (_ <- 0 until 3) {
        first.bend(bones)
        second.bend(bones)
        turn(app)
        assert(!second.isLoaded && seen(app, middle) == "sky" && seen(app, aside) == "red")
      }
      executor.runAll()
      assert(app.nextFrame() && second.isLoaded)
      first.close()
      second.bend(bones)
      app.draw(app.look(Pga3dMotor.id))(_ => ())
      assert(seen(app, middle) == "sky" && seen(app, aside) == "blue")
      ()
    }
  }

  cardTest("lines of a frame are over the scene and its glass, unless a thing hides them, and the next frame has none") { card =>
    Using.resource(sceneApp(card, new HeldExecutor, loadsAtOnce = true)) { app =>
      def box(name: String, state: MaterialState, z: Double): Unit = {
        val made = app.build(name)(Model(SolidMesh.box(name, ModelLoader.magentaBox.box), Material(name, state, baseColor = LinearColor(0.02, 0.02, 0.8))))
        app.scene.move(made.root, at(0, -0.5, z))
      }

      /** of the white of the screen, and all else is blue */
      def redWithLine(distance: Double): Double = {
        app.nextFrame()
        app.lines.add(Pga3dPoint(-1, 0, distance), Pga3dPoint(1, 0, distance), LineColor.white, width = 5)
        app.draw(app.look(Pga3dMotor.id))
        app.pixel(middle.x, middle.y).radiance.r * app.picture.scale / HdrPicture.white
      }

      box("glass", MaterialState.Blended, z = 4)
      assert(Math.abs(redWithLine(5) - 1) < 1e-3)
      turn(app)
      assert(app.lines.size == 0 && app.pixel(middle.x, middle.y).radiance.r * app.picture.scale < 0.5 * HdrPicture.white)
      box("wall", MaterialState.Opaque, z = 8)
      assert(Math.abs(redWithLine(5) - 1) < 1e-3 && redWithLine(12) < 0.5)
    }
  }

  cardTest("a turn of the loop never changes in the middle: what is read between nextFrame and draw comes with the next one") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor)) { app =>
      val car = app.load(carFile)
      app.scene.move(car.root, ahead)
      assert(app.nextFrame())
      executor.runAll()
      assert(!car.isLoaded)
      app.draw(app.look(Pga3dMotor.id))(_ => ())
      assert(seen(app, middle) == "magenta")
      turn(app)
      assert(car.isLoaded && seen(app, middle) == "red")
    }
  }

  cardTest("a run without a window has its models when `load` returns, those that a program makes too") { card =>
    Using.resource(sceneApp(card, new HeldExecutor, loadsAtOnce = true)) { app =>
      val car = app.load(carFile)
      assert(car.isLoaded && car.node("wheel_fl") != null)
      val tower = app.build("tower")(Model(SolidMesh.box("tower", ModelLoader.magentaBox.box), Material("paint", baseColor = LinearColor(0.02, 0.02, 0.8))))
      app.scene.move(tower.root, at(0, -0.5, 4))
      turn(app)
      assert(seen(app, middle) == "blue")
    }
  }

  cardTest("a forest: many places of one file, each with a box at first, and one of them moves") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor)) { app =>
      val cars = app.load(carFile, FlatArray.from(ArraySeq(Placement(ahead), Placement(at(-2.5, -0.75, 6)))))
      turn(app)
      val second = (x = 160 - aside.x, y = aside.y)
      assert(seen(app, middle) == "magenta" && seen(app, second) == "magenta" && seen(app, aside) == "sky")
      executor.runAll()
      turn(app)
      assert(seen(app, middle) == "red" && seen(app, second) == "red" && seen(app, aside) == "blue")
      app.scene.move(cars.root, 1, at(0, 50, 0))
      turn(app)
      assert(seen(app, middle) == "red" && seen(app, second) == "sky")
    }
  }

  cardTest("a placeholder is magenta on the screen at noon, at night, and in a frame that is too dark") { card =>
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    Using.resource(sceneApp(card, new HeldExecutor, environment = sky)) { app =>
      app.scene.move(app.load(carFile).root, at(0, -0.5, 3))
      for ((hours, ev) <- Seq((0, 15.0), (0, 20.0), (12, 15.0), (12, 8.0), (12, -4.0))) {
        sky.heavens = TestPlace.moscow.at(TestPlace.summerDay.plusSeconds(hours * 3600))
        app.exposure = Exposure.ofEv100(ev)
        turn(app)
        val Seq(r, g, b, _) = shownBy(app).rgba(80, 45): @unchecked
        assert(r > 180 && b > 180 && g < 130, s"$hours h later, EV $ev: $r $g $b")
      }
    }
  }

  cardTest("a placeholder seen by an eye is magenta by day and by lamps, and bright without a colour at night") { card =>
    Using.resource(sceneApp(card, new HeldExecutor, environment = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay.plusSeconds(12 * 3600))))) { app =>
      app.canvas.tone = app.scope(new EyeTone(app.glsl)(using app.device))
      app.scene.move(app.load(carFile).root, at(0, -0.5, 3))
      for (nitsOfWhite <- Seq(4e4, 10.0, 1.0, 0.01)) {
        app.exposure = 1 / nitsOfWhite
        turn(app)
        val Seq(r, g, b, _) = shownBy(app).rgba(80, 45): @unchecked
        assert(r > 180 && b > 180 && (g < 110 || nitsOfWhite < 1), s"$nitsOfWhite cd/m2 are white: $r $g $b")
      }
    }
  }

  cardTest("a placeholder of one's own shines in whites of the screen") { card =>
    given java.lang.foreign.Arena = java.lang.foreign.Arena.ofAuto()
    val lamp = Model(SolidMesh.box("lamp", ModelLoader.magentaBox.box), Material("lamp", baseColor = LinearColor.black, emission = LinearColor(0, 0.5, 0)))
    Using.resource(sceneApp(card, new HeldExecutor, placeholder = lamp)) { app =>
      app.scene.move(app.load(carFile).root, at(0, -0.5, 3))
      for (ev <- Seq(15.0, 20.0)) {
        app.exposure = Exposure.ofEv100(ev)
        turn(app)
        assert(Math.abs(app.pixel(80, 45).radiance.g * app.exposure / 0.5 - 1) < 0.1)
      }
    }
  }

  cardTest("without a placeholder there is nothing until the model is there") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor, placeholder = null)) { app =>
      val car = app.load(carFile)
      app.scene.move(car.root, ahead)
      turn(app)
      assert(seen(app, middle) == "sky")
      executor.runAll()
      turn(app)
      assert(seen(app, middle) == "red")
    }
  }

  cardTest("a model past the limits of the scene is refused by the next frame, by name, and one that fits comes after it") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor, placeholder = null, sceneLimits = SceneLimits(geometryBytes = 1 << 20))) { app =>
      turn(app)
      val taken = app.scene.geometry.taken
      app.build("hill")(Model(MeshShapes.leaves(100_000), Material("grass")))
      executor.runAll()
      val refused = intercept[ModelException](app.nextFrame())
      assert(refused.getMessage.nn.contains("hill"))
      assert(refused.getCause.isInstanceOf[SceneLimitException], refused.getCause)
      for (_ <- 0 until 4) turn(app)
      assert(app.scene.geometry.taken == taken)
      val car = app.load(carFile)
      executor.runAll()
      turn(app)
      assert(car.isLoaded)
    }
  }

  cardTest("a model closed before it is read, while it is read, when it is read, and when it stands there: nothing of it is left in the scene") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor, placeholder = null)) { app =>
      def taken: Seq[Long] = app.scene.memory.map(_.used)

      turn(app)
      val empty = taken
      def requireGone(when: String, car: LoadedModel): Unit = {
        for (_ <- 0 until 4) turn(app)
        assert(app.scene.roots.isEmpty && !car.isLoaded && car.isClosed, when)
        assert(taken == empty, when)
        assert(intercept[IllegalStateException](app.scene.move(car.root, ahead)).getMessage.nn.contains("is not in the scene any more"), when)
      }

      val before = app.load(carFile)
      before.close()
      executor.runAll()
      requireGone("before", before)

      val isReading = new CountDownLatch(1)
      @volatile var wasInterrupted = false
      val during = app.build("slow") {
        isReading.countDown()
        val until = System.nanoTime() + 20_000_000_000L
        while (!Thread.currentThread.isInterrupted && System.nanoTime() < until) Thread.onSpinWait()
        wasInterrupted = Thread.currentThread.isInterrupted
        ModelLoader.magentaBox
      }
      val loading = executor.begin()
      isReading.await()
      during.close()
      loading.join()
      assert(wasInterrupted)
      requireGone("during", during)

      val after = app.load(carFile)
      executor.runAll()
      after.close()
      requireGone("after", after)

      val there = app.load(carFile)
      executor.runAll()
      turn(app)
      assert(there.isLoaded && taken != empty)
      there.close()
      there.close()
      for (_ <- 0 until 4) turn(app)
      assert(app.scene.roots.isEmpty && taken == empty)
    }
  }

  for (loadsAtOnce <- Seq(false, true)) {
    cardTest(s"a file that is missing and one that is broken: ${if (loadsAtOnce) "read at once" else "read by a thread"}, the next turn throws once, with the path") { card =>
      val broken = Files.writeString(folder.resolve("broken.gltf"), Files.readString(carFile).nn.replace("\"count\": 36", "\"count\": 3600"))
      val missing = folder.resolve("missing.glb")
      val executor = new HeldExecutor
      Using.resource(sceneApp(card, executor, loadsAtOnce)) { app =>
        for ((file, problem) <- Seq(missing -> "there is no file", broken -> "accessor 1 ends at")) {
          turn(app)
          val car = app.load(file)
          app.scene.move(car.root, ahead)
          executor.runAll()
          val error = refusal(app)
          assert(error.getMessage.nn.startsWith(file.toAbsolutePath.toString) && error.getMessage.nn.contains(problem), error.getMessage)
          assert((car.failure eq error) && !car.isLoaded)
          turn(app)
          assert(seen(app, middle) == "magenta", "what is missing is seen")
          car.close()
        }
      }
    }
  }

  cardTest("an error may be taken by the program; one of a model that is closed is told to nobody; each turn throws one") { card =>
    val executor = new HeldExecutor
    Using.resource(sceneApp(card, executor)) { app =>
      val told = ArrayBuffer[String]()
      app.load(folder.resolve("a.glb")).onFailure(why => told += why.file)
      val closed = app.load(folder.resolve("b.glb"))
      app.load(folder.resolve("c.glb"))
      app.build("d")(throw new IllegalArgumentException("no such tower"))
      executor.runAll()
      closed.close()
      assert(refusal(app).file.endsWith("c.glb"))
      val ofProgram = refusal(app)
      assert(ofProgram.getMessage.nn.startsWith("d: ") && ofProgram.getMessage.nn.contains("no such tower"))
      turn(app)
      assert(told.size == 1 && told(0).endsWith("a.glb"))
    }
  }

  cardTest("an executor that takes no work is an error of the model too") { card =>
    Using.resource(sceneApp(card, _ => throw new RejectedExecutionException("full"))) { app =>
      app.load(carFile)
      assert(refusal(app).getMessage.nn.contains("car.gltf: the executor takes no work"))
      turn(app)
    }
  }

  cardTest("two loads of one file are two models: painted, moved and closed apart") { card =>
    Using.resource(sceneApp(card)) { app =>
      val left = app.load(carFile)
      val right = app.load(carFile)
      app.scene.move(left.root, at(1.3, -0.75, 6))
      app.scene.move(right.root, at(-1.3, -0.75, 6))
      val until = System.nanoTime() + 60_000_000_000L
      while (!left.isLoaded || !right.isLoaded) {
        assert(System.nanoTime() < until)
        turn(app)
      }
      val paint = left.model.nn.material("paint")
      app.scene.change(paint, paint.value.copy(baseColor = LinearColor(0.02, 0.02, 0.9)))
      turn(app)
      val ofLeft = (x = 80 - 18, y = 45)
      val ofRight = (x = 80 + 18, y = 45)
      assert(seen(app, ofLeft) == "blue" && seen(app, ofRight) == "red")
      left.close()
      turn(app)
      assert(seen(app, ofLeft) != "red" && seen(app, ofRight) == "red" && right.isLoaded)
    }
  }

  cardTest("an app that is closed while a model is read stops the reading and waits for its end; what has not begun never begins") { card =>
    val executor = new HeldExecutor
    val steps = ArrayBuffer[String]()
    val isReading = new CountDownLatch(1)
    val app = sceneApp(card, executor)
    var loading: VulkanTestThread | Null = null
    Using.resource(app) { app =>
      app.build("slow") {
        isReading.countDown()
        try Thread.sleep(60_000) catch {
          case e: InterruptedException =>
            Thread.sleep(200)
            steps.synchronized(steps += "the reading ends")
            throw e
        }
        ModelLoader.magentaBox
      }
      app.build("late") {
        steps.synchronized(steps += "a late one begins")
        ModelLoader.magentaBox
      }
      loading = executor.begin()
      isReading.await()
      turn(app)
    }
    steps.synchronized(steps += "the app is closed")
    executor.runAll()
    loading.nn.join()
    assert(steps == ArrayBuffer("the reading ends", "the app is closed"))
  }

  cardTest("loads from the common pool, some closed, some broken, while the program goes on, and it is closed in the middle of them") { card =>
    val failures = new AtomicInteger
    for (turnsMade <- Seq(1, 5, 40)) Using.resource(sceneApp(card)) { app =>
      val cars = ArraySeq.tabulate(30) { i =>
        val file = if (i % 10 == 3) folder.resolve("missing.glb") else carFile
        val car = app.load(file).onFailure(_ => failures.incrementAndGet())
        app.scene.move(car.root, at(i % 6 - 3, i / 6 - 3, 9))
        car
      }
      for (i <- 0 until turnsMade) {
        turn(app)
        if (i % 3 == 0) cars(i % cars.size).close()
      }
    }
    assert(failures.get <= 9)
  }

  cardTest("a pass of the program draws over the scene, by its depth: behind the car nothing is seen of it, before the car it is") { card =>
    Using.resource(sceneApp(card, loadsAtOnce = true)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      app.scene.move(app.load(carFile).root, ahead)
      for ((distance, color) <- Seq(8.0 -> "red", 4.0 -> "blue")) {
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        val dot = Dot(Pga3dPoint(0, 0, distance), radius = 6, Radiance(0, 0, 3e4))
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(dot)))
        assert(seen(app, middle) == color)
      }
    }
  }

  cardTest("glass is drawn over the scene and over a pass of the program behind it, and a pass before it hides it") { card =>
    Using.resource(sceneApp(card, loadsAtOnce = true)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      val glass = Material("glass", baseColor = LinearColor(0.5, 0.5, 0.5), transmission = 1)
      val pane = app.build("pane")(Model(SolidMesh.box("pane", Pga3dAABB(Pga3dPoint(-9, -9, 4), Pga3dPoint(9, 9, 4.1))), glass))

      def nitsOf(distance: Double, hasPane: Boolean): Double = {
        app.scene.show(pane.root, hasPane)
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        val dot = Dot(Pga3dPoint(0, 0, distance), radius = 6, Radiance(0, 0, 1e6))
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(dot)))
        app.pixel(middle.x, middle.y).radiance.b
      }

      assert(Math.abs(nitsOf(8, hasPane = true) / nitsOf(8, hasPane = false) - 0.48) < 0.02)
      assert(nitsOf(2, hasPane = true) == nitsOf(2, hasPane = false))
    }
  }

  cardTest("two runs with models and a sky are the same bit for bit") { card =>
    def run(): (Seq[Seq[Int]], Seq[Double]) = {
      val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
      Using.resource(sceneApp(card, loadsAtOnce = true, frames = 12, environment = sky)) { app =>
        val cars = app.load(carFile, FlatArray.from(ArraySeq.tabulate(200)(i => Placement(at(i % 20 - 10, i / 20 - 5, 14 + i % 7)))))
        val wheel = cars.node("wheel_fl").nn
        while (app.nextFrame()) {
          app.scene.move(wheel, at(2.5, 0.75 + app.time, 0))
          app.scene.move(cars.root, 7, at(0, 0, 5 + app.time))
          sky.heavens = TestPlace.moscow.at(TestPlace.summerDay.plusMillis((app.time * 1e6).toLong))
          app.draw(app.look(at(0, app.time, 0)))(_ => ())
        }
        val shown = shownBy(app)
        val picture = HdrTestPixels.of(app.picture)(using app.device)
        (shown.all.map(shown.rgba(_, _)), picture.all.map((x, y) => picture.texel(x, y, 1)))
      }
    }
    val first = run()
    assert(first._1.distinct.size > 100)
    assert(first == run())
  }

  cardTest("a program that asks for no scene has none, and one that asks sees the sky") { card =>
    Using.resource(sceneApp(card)) { app =>
      turn(app)
      assert(app.pixel(3, 3).radiance == Radiance(0, 0, 0) && !app.report.contains("color_over_depth"))
      app.scene
      turn(app)
      assert(app.pixel(3, 3).radiance.b > 1000 && app.report.contains("color_over_depth"))
    }
  }
}

