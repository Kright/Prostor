package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.importer.TestFolders
import me.kright.prostor.light.LightSettings
import me.kright.prostor.loading.{LevelCost, LeveledModel, SceneSize}
import me.kright.prostor.model.{LinearColor, ModelException}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import org.scalatest.BeforeAndAfterAll

import java.nio.file.{Files, Path}
import java.util.concurrent.{CountDownLatch, Executor}
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** A model that gets finer and coarser in a program, against one that is loaded so. */
class LeveledModelSuite extends ProstorAppTests with BeforeAndAfterAll {
  private val folder = Files.createTempDirectory("prostor-leveled")
  private lazy val file = TestHillFile.write(folder.resolve("hill.gltf"))
  private val alone: Executor = _ => ()
  /** its maps depend on what was drawn before by a pixel or two on llvmpipe; that they follow the versions is seen by their own suite */
  private val withoutSun = AppSettings(light = LightSettings(sun = null))
  private val grains = ArraySeq(1.0, 0.1, 0.03, 0.0)

  override def afterAll(): Unit = {
    try super.afterAll() finally TestFolders.delete(folder)
  }

  private def withApp[T](card: VulkanPhysicalDevice, cache: Path = folder.resolve("cache"), limits: SceneLimits | Null = null)(body: ProstorApp => T): T =
    Using.resource(new ProstorApp("test", 320, 200, new HeadlessRun(10_000), validation = VulkanValidation.Core, card = sameAs(card), cache = cache, sceneLimits = _ => limits,
      lods = new LodByError(pixels = 0.01), startWith = _ => withoutSun))(body)

  private def withTree[T](app: ProstorApp, executor: Executor = alone)(body: LeveledModel => T): T = {
    import app.given
    Using.resource(LeveledModel.open(app.modelReaders.source(file), app.modelCache.nn, app.scene, executor))(body)
  }

  private def at(x: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, -1.2, 5)).toMotor

  private def pass(app: ProstorApp, frames: Int = 6): Unit = for (_ <- 0 until frames) {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))
  }

  private def light(app: ProstorApp): ArraySeq[Byte] = {
    pass(app)
    ArraySeq.unsafeWrapArray(LightBytes.of(app))
  }

  private def differing(a: ArraySeq[Byte], b: ArraySeq[Byte]): Int = (0 until a.size by 8).count(i => (i until i + 8).exists(k => a(k) != b(k)))

  private def requireSame(a: ArraySeq[Byte], b: ArraySeq[Byte], what: String): Unit = assert(differing(a, b) == 0, what)

  private def requireOther(a: ArraySeq[Byte], b: ArraySeq[Byte], what: String): Unit = assert(differing(a, b) > 100, what)

  /** what a program sees that has never had another grain */
  private def lightAt(card: VulkanPhysicalDevice, grain: Double)(change: (Scene, SceneModel, SceneNode) => Unit = (_, _, _) => ()): ArraySeq[Byte] = withApp(card) { app =>
    withTree(app) { tree =>
      assert(tree.prepare(grain) && tree.show())
      val node = app.scene.add(tree.model.nn, at(0))
      change(app.scene, tree.model.nn, node)
      light(app)
    }
  }

  /** the device takes up to 2 KB more for an image than its texels have */
  private def requireGrown(from: SceneSize, to: SceneSize, by: SceneSize): Unit = {
    assert(from.geometry + by.geometry == to.geometry)
    assert(Math.abs(to.imageBytes - from.imageBytes - by.imageBytes) <= 2 * 2048)
  }

  private def taken(app: ProstorApp): SceneSize = {
    assert(app.scene.geometry.returning == GeometrySize.zero && app.scene.images.returning == 0)
    SceneSize(app.scene.geometry.taken, app.scene.images.taken)
  }

  cardTest("finer and coarser: each grain is drawn as if it had been the first, all of it as `load` draws it, and it costs what was told") { card =>
    val expected = grains.map(grain => grain -> lightAt(card, grain)()).toMap
    for ((fine, coarse) <- grains.zip(grains.tail)) requireOther(expected(fine), expected(coarse), s"$fine and $coarse")
    withApp(card) { app =>
      app.scene.move(app.load(file).root, at(0))
      while (app.loading.isGoingOn) pass(app, frames = 1)
      requireSame(light(app), expected(0), "loaded")
    }

    withApp(card) { app =>
      pass(app)
      val empty = taken(app)
      withTree(app) { tree =>
        assert(tree.model == null && tree.grain.isInfinite && !tree.show() && taken(app) == empty)
        var node: SceneNode | Null = null
        for (grain <- grains ++ grains.reverse ++ ArraySeq(0.0, 1.0)) {
          val before = taken(app)
          val cost = tree.costOf(grain)
          assert(tree.prepare(grain))
          requireGrown(from = before, to = taken(app), by = cost.comes)
          val model = tree.model
          assert(tree.show() && tree.grain == grain && (model == null || (tree.model eq model)))
          if (node == null) node = app.scene.add(tree.model.nn, at(0))
          requireSame(light(app), expected(grain), s"$grain")
          requireGrown(from = taken(app), to = before + cost.comes, by = cost.goes)
          assert(tree.costOf(grain) == LevelCost(SceneSize.zero, SceneSize.zero))
        }
      }
      pass(app)
      assert(taken(app) == empty)
    }
  }

  cardTest("a model that is moved, hidden and painted between `prepare` and `show` keeps all that; one that is closed there leaves nothing") { card =>
    def change(scene: Scene, model: SceneModel, node: SceneNode): Unit = {
      scene.move(node, at(0.5))
      scene.show(node.node("far"), isShown = false)
      scene.change(model.material("grass"), model.material("grass").value.copy(baseColor = LinearColor(0.2, 1, 0.3)))
    }

    withApp(card) { app =>
      pass(app)
      val empty = taken(app)
      withTree(app) { tree =>
        tree.prepare(1)
        tree.show()
        val node = app.scene.add(tree.model.nn, at(0))
        pass(app)
        tree.prepare(0)
        change(app.scene, tree.model.nn, node)
        requireSame(light(app), lightAt(card, 1)(change), "not shown yet")
        assert(tree.grain == 1)
        tree.show()
        requireSame(light(app), lightAt(card, 0)(change), "shown")
        tree.prepare(1)
        tree.close()
        assert(!tree.show() && !tree.prepare(0.03) && app.scene.roots.isEmpty)
      }
      pass(app)
      assert(taken(app) == empty)

      withTree(app) { tree =>
        tree.prepare(1)
        tree.show()
        tree.prepare(0)
        tree.model.nn.close()
        tree.show()
      }
      withTree(app)(_.prepare(0.03))
      pass(app)
      assert(taken(app) == empty)
    }
  }

  cardTest("the last grain that was asked for counts: before `show` it takes the place of the other, and a call on its way ends without a result, as one of a closed model does") { card =>
    withApp(card) { app =>
      pass(app)
      val empty = taken(app)
      withTree(app) { tree =>
        assert(tree.prepare(0) && tree.prepare(1))
        pass(app)
        val coarse = taken(app)
        assert(tree.show() && tree.grain == 1 && !tree.show() && coarse == taken(app))
        assert(tree.prepare(0) && tree.prepare(1) && tree.show())
        pass(app)
        assert(taken(app) == coarse)
      }

      for (isClosed <- ArraySeq(false, true)) {
        val (isInside, mayGo) = (new CountDownLatch(1), new CountDownLatch(1))
        val held: Executor = _ => {
          isInside.countDown()
          mayGo.await()
        }
        withTree(app, held) { tree =>
          var first, second = true
          val early = new VulkanTestThread("early")({ first = tree.prepare(0) })
          isInside.await()
          val late = if (isClosed) null else new VulkanTestThread("late")({ second = tree.prepare(1) })
          if (isClosed) tree.close() else while (late.nn.thread.getState.toString != "BLOCKED") Thread.onSpinWait()
          assert(!tree.show())
          mayGo.countDown()
          early.join()
          if (late != null) late.join()
          assert(!first && second && tree.show() == !isClosed)
          if (!isClosed) assert(tree.grain == 1)
        }
        pass(app)
        assert(taken(app) == empty, s"closed $isClosed")
      }
    }
  }

  cardTest("threads ask for grains at random while the loop shows, moves and closes: at the end it is as the last one asked, and all comes back") { card =>
    withApp(card) { app =>
      import app.given
      pass(app)
      val empty = taken(app)
      val places = new Random(1)
      for (seed <- 0 until 3) {
        withTree(app, java.util.concurrent.ForkJoinPool.commonPool) { tree =>
          val threads = ArraySeq.tabulate(3)(i => new VulkanTestThread(s"streamer $i")({
            val random = new Random(10 * seed + i)
            for (_ <- 0 until 12) tree.prepare(grains(random.nextInt(grains.size)))
          }))
          var node: SceneNode | Null = null
          while (threads.exists(_.thread.isAlive)) {
            if (tree.show() && node == null) node = app.scene.add(tree.model.nn, at(0))
            if (node != null) app.scene.move(node, at(places.nextDouble()))
            pass(app, frames = 1)
          }
          threads.foreach(_.join())
          if (seed > 0) {
            assert(tree.prepare(0.03) && tree.show())
            if (node == null) node = app.scene.add(tree.model.nn, at(0))
            app.scene.move(node, at(0))
            requireSame(light(app), lightAt(card, 0.03)(), "the last one")
          }
        }
        pass(app)
        assert(taken(app) == empty)
      }
    }
  }

  cardTest("what does not fit is refused, and what is shown stays; a coarser grain fits") { card =>
    withApp(card, limits = SceneLimits(geometryBytes = 400_000, imageBytes = 300_000, objects = 64, materials = 64)) { app =>
      withTree(app) { tree =>
        tree.prepare(1)
        tree.show()
        app.scene.add(tree.model.nn, at(0))
        val before = light(app)
        val room = taken(app)
        assert(!app.scene.images.fits(tree.costOf(0).comes.imageBytes))
        intercept[SceneLimitException](tree.prepare(0))
        requireSame(light(app), before, "refused")
        assert(!tree.show() && tree.grain == 1 && taken(app) == room)
        assert(tree.prepare(0.1) && tree.show())
        requireOther(light(app), before, "a coarser one")
      }
    }
  }

  cardTest("a prepared file that is spoilt is told, what is shown stays, and the next `open` makes it anew") { card =>
    val cache = folder.resolve("spoilt")
    withApp(card, cache) { app =>
      withTree(app) { tree =>
        tree.prepare(1)
        tree.show()
        app.scene.add(tree.model.nn, at(0))
        val before = light(app)
        val prepared = app.modelCache.nn.file(app.modelReaders.source(file))
        val bytes = Files.readAllBytes(prepared)
        Files.write(prepared, bytes.updated(bytes.length - 3, (bytes(bytes.length - 3) ^ 1).toByte))
        assert(intercept[ModelException](tree.prepare(0)).getMessage.nn.contains("is spoilt"))
        requireSame(light(app), before, "spoilt")
        assert(tree.grain == 1)
      }
      withTree(app) { tree =>
        tree.prepare(0)
        tree.show()
        app.scene.add(tree.model.nn, at(0))
        requireSame(light(app), lightAt(card, 0)(), "made anew")
      }
    }
  }
}
