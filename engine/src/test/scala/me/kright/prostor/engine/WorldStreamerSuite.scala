package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.importer.{TestFolders, TestShelf}
import me.kright.prostor.light.{Beam, Lamp, LampColor, LightSettings}
import me.kright.prostor.loading.{BackgroundWork, GrainByPixels, HeldExecutor, LeveledModel, PartFile, PartModel, SceneSize, StreamedPart, WholeWithin, WorldPart, WorldStreamer}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import org.scalatest.BeforeAndAfterAll

import java.nio.file.{Files, Path}
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

class WorldStreamerSuite extends ProstorAppTests with BeforeAndAfterAll {
  private val folder = Files.createTempDirectory("prostor-world")
  private lazy val hill = TestHillFile.write(folder.resolve("hill.gltf"))
  private lazy val other = TestHillFile.write(folder.resolve("other").resolve("hill.gltf"))
  private val lamp = Lamp(Beam.cone(candela = 900, inner = 0.9, outer = 1.35), LampColor.ofKelvin(2500), reach = 5)
  private val roomy = SceneLimits(geometryBytes = 8 << 20, imageBytes = 32 << 20, objects = 4096, materials = 256)

  /** the hill is as coarse as it can be from 3 km, and whole at 6 m */
  private val fine = new GrainByPixels(pixels = 0.01)

  override def afterAll(): Unit = {
    TestFolders.delete(folder)
    super.afterAll()
  }

  private def withApp[T](card: VulkanPhysicalDevice, limits: SceneLimits = roomy, isAtOnce: Boolean = true, executor: Executor = ForkJoinPool.commonPool,
                         cache: Path = folder.resolve("cache"), tell: String => Unit = _ => ())(body: ProstorApp => T): T =
    Using.resource(new ProstorApp("test", 320, 200, new HeadlessRun(Int.MaxValue, loadsAtOnce = isAtOnce), validation = VulkanValidation.Core, card = sameAs(card), cache = cache,
      sceneLimits = _ => limits, lods = new LodByError(pixels = 0.01), startWith = _ => AppSettings(light = LightSettings(sun = null)), executor = executor, tell = tell))(body)

  private def at(x: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, 0, 0)).toMotor

  private def boxAt(x: Double, z: Double): Pga3dAABB = Pga3dAABB(Pga3dPoint(x - 2, -2, z - 2), Pga3dPoint(x + 2, 2, z + 2))

  private def partAt(x: Double, file: Path = hill): WorldPart = WorldPart(s"at $x", boxAt(x, z = 8), PartFile(file, Placement.at(x, -1.2, 8)))

  private def eye(app: ProstorApp, x: Double, speed: Double = 0): Viewpoint = app.look(at(x)).copy(forecast = Pga3dVector(speed, 0, 0))

  private def turn(app: ProstorApp, x: Double, speed: Double = 0)(change: => Unit = ()): Unit = {
    assert(app.nextFrame())
    app.world.follow(eye(app, x, speed))
    change
    app.draw(eye(app, x))
  }

  private def turns(app: ProstorApp, x: Double, count: Int = 6): Unit = for (_ <- 0 until count) turn(app, x)()

  /** turns until nothing is on its way */
  private def await(app: ProstorApp, x: Double)(change: => Unit = ()): Unit = {
    val endNs = System.nanoTime() + 60_000_000_000L
    while ({
      turn(app, x)(change)
      !app.world.isSettled
    }) {
      assert(System.nanoTime() < endNs, s"nothing settles, ${app.world.missing} parts are missing")
      Thread.sleep(1)
    }
  }

  private def light(app: ProstorApp): ArraySeq[Byte] = ArraySeq.unsafeWrapArray(LightBytes.of(app))

  private def taken(app: ProstorApp): (SceneSize, Int, Int) = {
    import app.given
    app.device.queue.flush().await()
    app.nextFrame()
    app.draw(eye(app, 0))
    app.device.queue.flush().await()
    app.nextFrame()
    app.draw(eye(app, 0))
    (SceneSize(app.scene.geometry.taken - app.scene.geometry.returning, app.scene.images.taken - app.scene.images.returning),
      app.scene.tables.objects.slots.taken - app.scene.tables.objects.slots.returning, app.scene.tables.materials.numbers.taken - app.scene.tables.materials.numbers.returning)
  }

  cardTest("the nearer, the finer: a part is as fine as its distance asks, a file of two parts as the nearer one, and the picture is that of the same grains without a world") { card =>
    withApp(card) { app =>
      val world = app.world
      world.rule = fine
      val (near, far) = (world.add(partAt(0)), world.add(partAt(3000)))
      val lonely = world.add(partAt(500, other))
      assert(world.isSettled == false && !near.isThere && near.grain.isInfinite)
      turn(app, 0)(assert(world.arrived.toSet == Set(near, far, lonely) && world.isSettled && world.missing == 0))
      val pixel = 0.01 * eye(app, 0).pixelAngle
      assert(near.grain <= 6 * pixel && near.grain > 6 * pixel / 1.5 && far.grain == near.grain)
      assert(lonely.grain <= 500 * pixel && lonely.grain > 300 * pixel)
      turn(app, 0)(assert(world.arrived.isEmpty && world.left.isEmpty))

      turns(app, 0)
      val drawn = light(app)
      val expected = withApp(card) { same =>
        import same.given
        Using.resource(LeveledModel.open(same.modelReaders.source(hill), same.modelCache.nn, same.scene)) { tree =>
          tree.prepare(near.grain)
          tree.show()
          same.scene.add(tree.model.nn, Placement.at(0, -1.2, 8))
          for (_ <- 0 until 6) {
            same.nextFrame()
            same.draw(eye(same, 0))
          }
          light(same)
        }
      }
      assert(drawn == expected)
      turn(app, 500)()
      assert(lonely.grain < 7 * pixel)
    }
  }

  cardTest("a model of a reader of the program's own comes as a file does: read once for all its parts, all runs and all grains") { card =>
    val own = Files.createTempDirectory(folder, "shelf")
    val shelf = TestShelf.write(own.resolve("post.shelf"), "post" -> 1)

    def part(x: Double): WorldPart = WorldPart(s"at $x", boxAt(x, z = 8), PartFile(shelf.source("post"), Placement.at(x, -1.2, 8)))

    for (_ <- 0 until 2) withApp(card, cache = own.resolve("cache")) { app =>
      app.world.rule = new WholeWithin(100)
      val (near, far) = (app.world.add(part(0)), app.world.add(part(3000)))
      turn(app, 0)()
      assert(near.isThere && !far.isThere && near.nodesOf(shelf.source("post")).size == 1 && near.nodesOf(shelf.file).isEmpty)
      turn(app, 3000)()
      assert(far.isThere && far.failure == null)
    }
    assert(shelf.reads.get == 1)
  }

  cardTest("what lies ahead is loaded before the viewer is there") { card =>
    withApp(card) { app =>
      app.world.rule = fine
      val part = app.world.add(partAt(1200))
      turn(app, 0)()
      val before = part.grain
      turn(app, 0, speed = 500)()
      assert(part.grain < before / 2)
    }
  }

  cardTest("after a hundred comings and goings there are as many lamps, objects, materials and bytes as at first; lamps go with the nodes of their part") { card =>
    withApp(card) { app =>
      val world = app.world
      world.rule = new WholeWithin(50)
      val posts = PartFile(other, FlatArray.from(ArraySeq.tabulate(5)(i => Placement.at(i - 2, 0, 9))))
      world.add(new WorldPart("here", boxAt(0, z = 8), PartFile(hill, Placement.at(0, -1.2, 8)), posts))
      world.add(partAt(1000))

      def go(x: Double): Unit = turn(app, x) {
        for (part <- world.arrived; node <- part.nodesOf(other)) app.lights.add(lamp, node, "near")
      }

      app.lights
      val empty = taken(app)
      go(0)
      val (first, lamps) = (taken(app), app.lights.count)
      assert(lamps == 5 && first != empty)
      // there is room for all, so parts leave when they are told to
      for (_ <- 0 until 100) {
        val here = world.all.find(_.isThere).get
        here.close()
        assert(!here.isThere)
        world.add(here.part)
        go(0)
        assert(world.arrived.map(_.part.name) == ArraySeq("here"))
      }
      assert(taken(app) == first && app.lights.count == lamps)

      val shared = world.add(new WorldPart("shared", boxAt(0, z = 8), PartFile(hill, Placement.at(3, -1.2, 8)), posts))
      go(0)
      assert(app.lights.count == 2 * lamps)
      val alone = world.add(partAt(0))
      for (_ <- 0 until 10) {
        alone.remake()
        go(0)
        assert(world.arrived.toSet.contains(shared))
      }
      // `count` is the highest number: the lamps of before go after the new ones have come
      assert(app.lights.count <= 4 * lamps)
      alone.close()
      shared.close()
      assert(taken(app) == first)
      world.all.foreach(_.close())
      assert(taken(app) == empty)
    }
  }

  cardTest("when memory is short what is not wanted goes first, the farthest before others; then all is coarser, and that is told once with the name of the limit") { card =>
    val told = ArrayBuffer[String]()
    val whole = withApp(card) { app =>
      val before = taken(app)._1
      app.world.rule = new WholeWithin(1e6)
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._1 - before
    }
    // each file has the images of the other
    val files = ArraySeq.tabulate(4)(i => TestHillFile.write(folder.resolve(s"hill $i").resolve("hill.gltf")))
    withApp(card, roomy.copy(geometryBytes = 3 * whole.geometry.bytes * 2), tell = told += _) { app =>
      val world = app.world
      world.rule = new WholeWithin(100)
      val parts = files.zipWithIndex.map((file, i) => world.add(partAt(1000.0 * i, file)))
      val lefts = ArrayBuffer[String]()
      for (i <- 0 until 4; _ <- 0 until 6) turn(app, 1000.0 * i)(lefts ++= world.left.map(_.part.name))
      assert(lefts.toSeq == lefts.distinct.toSeq && lefts.head == "at 0.0" && parts(3).isThere && !parts(0).isThere && world.coarser == 1 && told.isEmpty)

      world.rule = new GrainByPixels()
      parts.foreach(_.isKept = true)
      for (_ <- 0 until 10) turn(app, 0)()
      assert(world.coarser > 1 && told.size == 1 && told.head.contains("geometryBytes"), told)
      assert(app.scene.geometry.fill <= 1)
    }
  }

  cardTest("threads load while the viewer goes to and fro, parts are closed, added, kept and made anew: at the end it is the picture of a world that stood still, and all comes back") { card =>
    val expected = withApp(card) { app =>
      for (i <- 0 until 8) app.world.add(partAt(4.0 * i, if (i % 2 == 0) hill else other))
      turns(app, 0)
      light(app)
    }
    withApp(card, isAtOnce = false) { app =>
      turnUntilReady(app)
      val empty = taken(app)
      val world = app.world
      val random = new Random(1)
      val parts = ArrayBuffer.tabulate(8)(i => world.add(partAt(4.0 * i, if (i % 2 == 0) hill else other)))
      for (_ <- 0 until 400) turn(app, random.nextInt(4) * 1000.0) {
        val i = random.nextInt(parts.size)
        random.nextInt(8) match {
          case 0 =>
            parts(i).close()
            parts(i) = world.add(parts(i).part)
          case 1 => parts(i).isKept = !parts(i).isKept
          case 2 => parts(i).remake()
          case _ => ()
        }
      }
      parts.foreach(_.isKept = false)
      // what is finer than it has to be stays so while there is room
      for (part <- parts) part.close()
      await(app, 0)()
      assert(taken(app) == empty)
      for (i <- 0 until 8) world.add(partAt(4.0 * i, if (i % 2 == 0) hill else other))
      await(app, 0)()
      turns(app, 0)
      assert(light(app) == expected)
    }
  }

  cardTest("whichever work ends after its part was closed, made anew or kept, the world has not settled before it, and nothing of it stays") { card =>
    val executor = new HeldExecutor
    withApp(card, isAtOnce = false, executor = executor) { app =>
      app.scene
      executor.runAll()
      turnUntilReady(app)
      // the first trim of the cache would be counted among the works of the world
      app.modelCache.nn.trim()
      val world = app.world
      world.rule = fine
      val empty = taken(app)
      val changes = ArraySeq[(String, StreamedPart => Unit)](("closed", _ => ()), ("made anew and closed", _.remake()), ("kept and closed", _.isKept = true))
      for ((name, change) <- changes) {
        var number = 0
        var isReached = true
        while (isReached) {
          var late: Runnable | Null = null
          var count = 0

          /** all but the work of this number */
          def turnAndWork(): Unit = {
            turn(app, 0)()
            while (!executor.held.isEmpty) executor.held.poll().nn match {
              case work: BackgroundWork[?] =>
                if (count == number) late = work else work.run()
                count += 1
              case help => help.run()
            }
          }

          val part = world.add(partAt(0))
          while (late == null && !world.isSettled) turnAndWork()
          change(part)
          for (_ <- 0 until 6) turnAndWork()
          part.close()
          for (_ <- 0 until 6) turnAndWork()
          val work = late
          isReached = work != null
          if (work != null) {
            assert(!world.isSettled, s"$name, work $number")
            work.run()
          }
          while (!world.isSettled) turnAndWork()
          assert(taken(app) == empty, s"$name, work $number")
          number += 1
        }
        assert(number > 4, name)
      }
    }
  }

  cardTest("a world that is closed at any moment leaves nothing, not of parts either that were closed while something of them was on its way") { card =>
    val executor = new HeldExecutor
    withApp(card, isAtOnce = false, executor = executor) { app =>
      import app.given
      app.scene
      executor.runAll()
      turnUntilReady(app)
      val empty = taken(app)
      for (count <- 0 until 12; isWorkDone <- ArraySeq(false, true)) {
        val world = new WorldStreamer(app.scene, roomy, app.modelCache, executor)
        world.rule = fine
        world.mostSeconds = 0
        val parts = ArraySeq(world.add(partAt(0)), world.add(partAt(4, other)))
        for (i <- 0 until count) {
          app.nextFrame()
          world.follow(eye(app, 0))
          app.draw(eye(app, 0))
          if (isWorkDone || i < count - 1) executor.runAll()
        }
        parts.foreach(_.close())
        world.close()
        executor.runAll()
        assert(taken(app) == empty, s"after $count frames, the last work done: $isWorkDone")
      }
    }
  }

  cardTest("in a small memory threads bring a world to who jumps about: nothing is over the limits, `arrived` and `left` tell all, and at each rest nothing is missing") { card =>
    val files = ArraySeq.tabulate(6)(i => TestHillFile.write(folder.resolve(s"small ${card.name.hashCode} $i").resolve("hill.gltf")))
    val whole = withApp(card) { app =>
      app.world.rule = new WholeWithin(1e6)
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._1
    }
    withApp(card, roomy.copy(geometryBytes = 5 * whole.geometry.bytes), isAtOnce = false) { app =>
      turnUntilReady(app)
      val world = app.world
      world.rule = new GrainByPixels(seenTo = 1500, pixels = 0.01)
      val parts = ArraySeq.tabulate(24)(i => world.add(partAt(250.0 * i, files(i % files.size))))
      val there = scala.collection.mutable.HashSet[StreamedPart]()

      def look(): Unit = {
        there --= world.left
        there ++= world.arrived
        assert(there == parts.filter(_.isThere).toSet && app.scene.geometry.fill <= 1)
      }

      val random = new Random(3)
      for (_ <- 0 until 20) {
        for (_ <- 0 until 30) turn(app, random.nextInt(24) * 250.0)(look())
        val x = random.nextInt(24) * 250.0
        await(app, x)(look())
        assert(world.missing == 0 && parts.forall(part => part.isThere || (part.part.box.min.x - x).abs > 1500 / world.coarser - 10))
      }
    }
  }

  cardTest("each frame does one thing at least and no more when its time is over; a hole is counted until its part stands") { card =>
    val executor = new HeldExecutor
    withApp(card, isAtOnce = false, executor = executor) { app =>
      app.scene
      executor.runAll()
      turnUntilReady(app)
      val world = app.world
      world.mostSeconds = 0
      val parts = ArraySeq.tabulate(5)(i => world.add(partAt(4.0 * i)))
      val counts = ArrayBuffer[Int]()
      while (!world.isSettled) {
        turn(app, 0)(assert(world.arrived.size <= 1 && (counts.forall(_ == 0) || world.missing == parts.count(!_.isThere))))
        executor.runAll()
        counts += world.missing
      }
      assert(counts.contains(5) && counts.last == 0 && parts.forall(_.isThere))
    }
  }

  cardTest("a model that the program makes stands whole; made anew it takes the place of the old one, which is shown until then") { card =>
    withApp(card) { app =>
      var height = 1.0
      val yard = app.world.add(WorldPart("yard", boxAt(0, z = 8), PartModel(Placement.at(0, 0, 8)) {
        Model(SolidMesh.cone("cone", radius = 1, toRadius = 0.5, y = 0, toY = height), Material("clay"))
      }))
      turn(app, 0)()
      val before = yard.nodes.head
      val old = light(app)
      height = 2
      turn(app, 0)(assert(app.world.arrived.isEmpty))
      yard.remake()
      turn(app, 0)(assert(app.world.arrived == ArraySeq(yard)))
      assert((yard.nodes.head ne before) && app.scene.roots == yard.nodes && light(app) != old)
    }
  }

  cardTest("what cannot fit is done without: the world settles, the rest stands, and it comes when there is room") { card =>
    withApp(card, SceneLimits(geometryBytes = 200_000, imageBytes = 1 << 20, objects = 64, materials = 16)) { app =>
      val world = app.world
      val balls = ArraySeq.tabulate(3) { i =>
        world.add(WorldPart(s"ball $i", boxAt(4.0 * i, z = 8), PartModel(Placement.at(4.0 * i, 0, 8)) {
          Model(SolidMesh.sphere(s"ball $i", radius = 1, rings = 34), Material(s"clay $i"))
        }))
      }
      turns(app, 0, count = 200)
      assert(world.isSettled && world.missing == 2 && balls.count(_.isThere) == 1 && balls.forall(_.failure == null) && world.coarser > 1)
      val (there, absent) = balls.partition(_.isThere)
      there.head.close()
      absent.last.close()
      turns(app, 500)
      turns(app, 0)
      assert(absent.head.isThere && world.coarser == 1)
    }
  }

  cardTest("models that are not of the world count towards the limits: beside them the world gets coarser, and it is finer again when they go") { card =>
    val files = ArraySeq.tabulate(2)(i => TestHillFile.write(folder.resolve(s"beside $i").resolve("hill.gltf")))
    val whole = withApp(card) { app =>
      app.world.rule = new WholeWithin(100)
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._1
    }
    withApp(card, roomy.copy(geometryBytes = 5 * whole.geometry.bytes)) { app =>
      val world = app.world
      world.rule = new WholeWithin(100)
      files.zipWithIndex.foreach((file, i) => world.add(partAt(20.0 * i, file)))
      turns(app, 0)
      assert(world.coarser == 1 && world.all.forall(_.isThere))
      val other = app.load(hill)
      turns(app, 0)
      assert(world.coarser > 1)
      other.close()
      turns(app, 0, count = 2 * 64)
      assert(world.coarser == 1)
    }
  }

  cardTest("who goes far leaves no more objects than the limit has, though memory is there for all") { card =>
    val objects = withApp(card) { app =>
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._2
    }
    withApp(card, roomy.copy(objects = 3 * objects)) { app =>
      app.world.rule = new WholeWithin(100)
      val parts = ArraySeq.tabulate(12)(i => app.world.add(partAt(500.0 * i)))
      for (i <- 0 until 12) {
        turns(app, 500.0 * i)
        assert(parts(i).isThere && app.scene.tables.objects.slots.taken <= 3 * objects)
      }
      assert(!parts.head.isThere)
    }
  }

  cardTest("a part that is kept after a plan has chosen it to go stays") { card =>
    val objects = withApp(card) { app =>
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._2
    }
    val executor = new HeldExecutor
    withApp(card, roomy.copy(objects = 3 * objects), isAtOnce = false, executor = executor) { app =>
      app.scene
      executor.runAll()
      turnUntilReady(app)
      app.world.rule = new WholeWithin(100)
      val parts = ArraySeq.tabulate(8)(i => app.world.add(partAt(500.0 * i)))
      for (i <- 0 until 8; _ <- 0 until 10) {
        parts.head.isKept = false
        turn(app, 500.0 * i)()
        executor.runAll()
        parts.head.isKept = true
        turn(app, 500.0 * i)()
        assert(parts.head.isThere || i == 0)
      }
      assert(parts.exists(!_.isThere))
    }
  }

  cardTest("what is not there comes coarse, and gets finer where it stands") { card =>
    val executor = new HeldExecutor
    withApp(card, isAtOnce = false, executor = executor) { app =>
      app.scene
      executor.runAll()
      turnUntilReady(app)
      val part = app.world.add(partAt(0))
      val grains = ArrayBuffer[Double]()
      while (!app.world.isSettled) {
        turn(app, 0)(if (part.isThere) grains += part.grain)
        executor.runAll()
      }
      assert(grains.head > 1e6 && grains.last < 0.1 && part.nodes.size == 1)
    }
  }

  cardTest("files that turn out to be too large when they are opened are closed, and not opened again and again") { card =>
    val whole = withApp(card) { app =>
      app.world.rule = new WholeWithin(100)
      app.world.add(partAt(0))
      turn(app, 0)()
      taken(app)._1
    }
    val files = ArraySeq.tabulate(5)(i => TestHillFile.write(folder.resolve(s"unknown $i").resolve("hill.gltf")))
    withApp(card, roomy.copy(geometryBytes = 3 * whole.geometry.bytes)) { app =>
      val world = app.world
      world.rule = new WholeWithin(100)
      val parts = files.zipWithIndex.map((file, i) => world.add(partAt(20.0 * i, file)))
      turns(app, 0, count = 20)
      val there = parts.map(_.isThere)
      assert(world.isSettled && world.missing == 0 && world.coarser > 1 && there.head && there.contains(false))
      turns(app, 0, count = 20)
      assert(world.isSettled && parts.map(_.isThere) == there)
    }
  }

  cardTest("a file that cannot be read is thrown by `follow` with its name, once; the rest of its part stands, and `remake` tries again") { card =>
    val absent = folder.resolve(s"later on ${card.name.hashCode}").resolve("hill.gltf")
    withApp(card) { app =>
      val part = app.world.add(new WorldPart("both", boxAt(0, z = 8), PartFile(hill, Placement.at(0, -1.2, 8)), PartFile(absent, Placement.at(3, -1.2, 8))))
      app.nextFrame()
      val why = intercept[ModelException](app.world.follow(eye(app, 0)))
      assert(why.getMessage.nn.contains(absent.toString))
      app.draw(eye(app, 0))
      turn(app, 0)(assert(part.isThere && part.nodes.size == 1 && part.failure.nn.file == absent.toString))

      var told = 0
      app.world.onFailure((of, _) => if (of eq part) told += 1)
      part.remake()
      turn(app, 0)()
      turn(app, 0)()
      assert(told == 1)
      TestHillFile.write(absent)
      part.remake()
      turn(app, 0)()
      assert(part.nodes.size == 2 && part.nodesOf(absent).size == 1 && part.failure == null && told == 1)
    }
  }

  cardTest("a part with a rule and a taker of failures of its own asks neither of the world") { card =>
    withApp(card) { app =>
      val told = ArrayBuffer[String]()
      app.world.rule = new WholeWithin(100)
      app.world.onFailure((part, _) => fail(s"$part is not of the world"))
      val far = app.world.add(partAt(3000), rule = new WholeWithin(5000))
      val farOfWorld = app.world.add(partAt(3000))
      val absent = folder.resolve("nowhere.gltf").nn
      app.world.add(partAt(0, absent)).onFailure(why => told += why.file)
      turns(app, 0)
      assert(far.isThere && !farOfWorld.isThere && told == ArrayBuffer(absent.toString))
    }
  }

  cardTest("a prepared file that is spoilt is made anew without a word, before it is there and when it gets finer") { card =>
    withApp(card, cache = folder.resolve("spoilt")) { app =>
      val file = app.modelCache.nn.file(app.modelReaders.source(hill))

      def spoil(): Unit = {
        val bytes = Files.readAllBytes(file)
        Files.write(file, bytes.updated(bytes.length - 3, (bytes(bytes.length - 3) ^ 1).toByte))
      }

      app.world.rule = fine
      val part = app.world.add(partAt(3000))
      turn(app, 0)()
      spoil()
      turn(app, 3000)()
      assert(part.isThere && part.failure == null && part.grain < 0.1 && app.world.arrived.isEmpty == false)
      turns(app, 3000)
      part.close()
      spoil()
      val again = app.world.add(partAt(3000))
      turn(app, 3000)()
      assert(again.isThere && again.failure == null)
    }
  }

  cardTest("a world without limits is refused with the line that mends it, and that line works") { card =>
    def app(limits: VulkanDevice => (SceneLimits | Null)): ProstorApp =
      new ProstorApp("test", 64, 40, new HeadlessRun(10), card = sameAs(card), sceneLimits = limits, cache = folder.resolve("cache"))

    Using.resource(app(_ => null)) { app =>
      assert(intercept[IllegalStateException](app.world).getMessage.nn.contains("sceneLimits = SceneLimits.ofCard()"))
    }
    // other programs take memory of the card meanwhile: the budget is read where the limits are made
    var budgetBytes, freeBytes = 0L
    Using.resource(app { device =>
      val heap = device.allocator.heaps.filter(_.deviceLocal).maxBy(_.bytes)
      budgetBytes = heap.budgetBytes
      freeBytes = heap.budgetBytes - heap.usedBytes
      SceneLimits.ofCard()(device)
    }) { app =>
      val limits = app.world.limits
      assert(limits.geometryBytes + limits.imageBytes <= 0.52 * budgetBytes && limits.geometryBytes <= 1e9)
      assert(limits.geometryBytes + limits.imageBytes > 0.3 * freeBytes)
    }
  }

  private def turnUntilReady(app: ProstorApp): Unit = {
    app.scene
    while (!app.isWorldReady) {
      app.nextFrame()
      app.draw(eye(app, 0))
      Thread.sleep(1)
    }
  }
}
