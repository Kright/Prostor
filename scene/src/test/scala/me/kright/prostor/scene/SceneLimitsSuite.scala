package me.kright.prostor.scene

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class SceneLimitsSuite extends SceneSuite, ReadmeListings {
  val limits = SceneLimits(geometryBytes = 500L << 20, imageBytes = 1300L << 20, objects = 100_000, materials = 5000)

  /** on the thread of a loader, by what the header of a file says */
  def isWorthLoading(scene: Scene, rock: GeometrySize, imageBytes: Long): Boolean =
    scene.geometry.fillWith(rock) < 0.85 && scene.images.fits(imageBytes)

  test("the example of limits is that of the README") {
    requireListed("val limits = SceneLimits")
    assert(limits.geometry.vertices > 11_000_000)
  }

  private def withLimits[T](limits: SceneLimits | Null)(body: Scene => T)(using VulkanDevice): T = withScope { scope =>
    body(scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = if (limits == null) SceneSizes() else limits)))
  }

  private val view = looking(TestScenes.at(0, 0, -20).pose.origin, 96, 64)

  private def passFrames(count: Int = 3)(using VulkanDevice): Unit = {
    for (_ <- 0 until count) device.queue.run("test/empty")(_ => ()).await()
    device.queue.flush()
  }

  /** by the count of the allocator */
  private def deviceBytes(using VulkanDevice): Long = device.allocator.heaps.filter(_.deviceLocal).map(_.ownBytes).sum

  private def buffers(using VulkanDevice): Seq[(String, Long)] =
    device.lifetimes.live.collect {
      case buffer: VulkanBuffer[?] => (buffer.label, buffer.raw.bytes)
      case buffer: VulkanIndexBuffer => (buffer.label, buffer.raw.bytes)
    }.toSeq.sorted

  deviceTest("models of mixed sizes, four times what fits, come and go at 85 % beside frames: no buffer is made or freed, and each mesh is what it was") {
    withScope(scope => withLimits(SceneLimits(geometryBytes = 8L << 20, objects = 1 << 12, materials = 1 << 12)) { scene =>
      val random = new Random(1)
      val sizes = new Random(2)
      val room = scene.geometry.room
      val models = ArraySeq.tabulate(1800) { i =>
        val vertices = (room.vertices * sizes.between(0.0005, 0.003)).toInt
        val triangles = 9 * (vertices * sizes.between(1, 3) / 9 + 1)
        Model(TestParts.mesh(sizes, s"$i", vertices, triangles, lods = sizes.between(1, 4), isColored = sizes.nextInt(5) == 0), Material("plain"))
      }
      val made = new ConcurrentLinkedQueue[SceneModel]()
      @volatile var wanted = GeometrySize.zero

      withPicture(view) { picture =>
        val frames = scope(new VulkanFrames)
        def frame(): Unit = {
          frames.frame(draw(_, scene, view, picture))
          // so one list is in flight at once: each has memory of its own
          device.queue.flush().await()
        }

        for (_ <- 0 until 20) frame()
        val (before, bytes) = (buffers, deviceBytes)
        assert(Seq("scene/positions", "scene/surfaces", "scene/indices", "scene/versions", "scene/drawn").forall(name => before.exists(_._1 == name)))

        val loader = new VulkanTestThread("loader")({
          for (model <- models) {
            wanted = GeometrySize.of(model.root.parts(0).mesh)
            while (scene.geometry.fillWith(wanted) > 0.85) Thread.sleep(0, 100_000)
            made.add(scene.load(model))
          }
          wanted = GeometrySize.zero
        })
        val standing = ArrayBuffer[SceneModel]()
        var came = 0
        while (loader.thread.isAlive || !made.isEmpty) {
          var model = made.poll()
          while (model != null) {
            scene.add(model, TestScenes.at(random.between(-9.0, 9.0), random.between(-6.0, 6.0), random.between(0.0, 90.0)))
            standing += model
            came += 1
            model = made.poll()
          }
          val returning = scene.geometry.returning.vertices / room.vertices.toDouble
          if (scene.geometry.fillWith(wanted) - returning > 0.85) for (_ <- 0 until 20) standing.remove(random.nextInt(standing.size)).close()
          frame()
          if (came % 20 == 0) assert(buffers == before, s"after $came models")
        }
        loader.join()
        assert(came == models.size && buffers == before && scene.geometry.fill > 0.75 && standing.size < models.size / 3)
        // what lists write their changes into
        assert(Math.abs(deviceBytes - bytes) <= (256 << 10))
        info(s"${standing.size} models stand, ${scene.geometry.vertexNumbers.holeCount} holes, ${bytes >> 20} MB")
        for (root <- random.shuffle(scene.roots.toSeq).take(30); part <- root.parts) requireInPool(scene.geometry, part.mesh)
        standing.foreach(_.close())
        frames.await()
        passFrames(200)
        assert(scene.geometry.taken == GeometrySize(0, 0, 1) && scene.geometry.returning == GeometrySize.zero, "of the empty chain")
      }
    })
  }

  deviceTest("from an empty scene to as many objects and materials as the limits say no buffer is made, and past them the tables grow") {
    val (objects, materials) = (3000, 40)
    withLimits(SceneLimits(geometryBytes = 1 << 20, objects = objects, materials = materials)) { scene =>
      val track = scene.trackCasters()
      withPicture(view) { picture =>
        val models = ArraySeq.tabulate(materials + 1)(i => Model(TestShapes.wall(1), Material(s"$i")))

        def frame(): Unit = device.queue.run("test/frame")(draw(_, scene, view, picture)).await()

        frame()
        val before = buffers
        assert(Seq("scene/drawn", "scene/chosen", "scene/commands").forall(name => before.exists(_._1 == name)), before)
        val random = new Random(1)
        def somewhere = TestScenes.at(random.between(-9.0, 9.0), random.between(-6.0, 6.0), random.between(0.0, 90.0))

        val loaded = models.take(materials).map(scene.load)
        for (batch <- (0 until objects).grouped(500)) {
          for (i <- batch) scene.add(loaded(i % materials), somewhere)
          frame()
          assert(buffers == before, s"with ${batch.last + 1} objects")
        }
        assert(scene.tables.objects.slots.taken == objects)
        scene.add(scene.load(models.last), somewhere)
        frame()
        passFrames()
        val names = buffers.diff(before).map(_._1)
        assert(Seq("scene/bounds", "scene/chosen", "scene/materials").forall(names.contains), names)
      }
      track.close()
    }
  }

  deviceTest("the picture with limits is that without, bit for bit") {
    val random = new Random(3)
    val meshes = ArraySeq(TestShapes.sphere(rings = 6, color = LinearColor(0.9, 0.2, 0.1)), TestShapes.wall(3), TestShapes.sphere(rings = 200))
    assert(meshes(2).indices.wide)
    val places = meshes.map(_ => TestScenes.at(random.between(-4.0, 4.0), random.between(-2.0, 2.0), random.between(0.0, 5.0)))

    def picture(limits: SceneLimits | Null) = withLimits(limits) { scene =>
      for ((mesh, place) <- meshes.zip(places)) scene.add(scene.load(Model(mesh, Material("plain", baseColor = LinearColor(0.7, 0.7, 0.7)))), place)
      drawn(scene, view)
    }

    requireEqual(picture(SceneLimits(geometryBytes = 32L << 20)), picture(null), "with limits and without")
  }

  deviceTest("a mesh and an image that do not fit are refused on the thread that asks, by name, with bytes and room, and the scene is what it was") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 1 << 20)) { scene =>
      val random = new Random(1)
      val small = TestShapes.sphere(rings = 6)
      scene.add(scene.load(Model(small, Material("plain", baseColorMap = TestShapes.plain("red", 255, 0, 0)))), TestScenes.at(0, 0, 0, scale = 3))
      val before = drawn(scene, view)
      val taken = (scene.geometry.taken, scene.images.taken, scene.tables.materials.numbers.taken)
      val live = device.lifetimes.live.size

      def refusal(model: Model): SceneLimitException = {
        var refused: SceneLimitException | Null = null
        new VulkanTestThread("loader")({ refused = intercept[SceneLimitException](scene.load(model)) }).join()
        refused.nn
      }

      val large = TestParts.mesh(random, "large", vertexCount = 30_000)
      val ofLarge = refusal(new Model(Node("both", Placement.id, ArraySeq(MeshPart(TestShapes.wall(1), Material("a")), MeshPart(large, Material("b"))), ArraySeq.empty), ArraySeq.empty))
      val free = scene.geometry.room.vertices - small.positions.size
      assert(ofLarge.what == "mesh 'large'" && ofLarge.bytes == GeometrySize.of(large).bytes)
      assert(ofLarge.getMessage.contains(s"mesh 'large' takes ${ofLarge.bytes} bytes and does not fit: 30000 vertices in a row, and at most ${free - 4} are free so, " +
        s"of ${scene.geometry.room.vertices} ${small.positions.size + 4} are taken, more by a larger `vertexShare`. "), ofLarge.getMessage)
      assert(ofLarge.getMessage.contains("or give the scene more `geometryBytes` of `SceneLimits`"))

      val poster = TestParts.texture(TestParts.image(random, "poster", 512, 512))
      val ofPoster = refusal(Model(TestShapes.wall(2), Material("wall", baseColorMap = TestParts.texture(TestParts.image(random, "bricks", 256, 256)), normalMap = poster)))
      assert(ofPoster.what == "image 'poster'" && ofPoster.bytes == (1 << 20))
      assert(ofPoster.getMessage.startsWith(s"image 'poster' takes 1048576 bytes and does not fit: of 1048576 for images "), ofPoster.getMessage)

      passFrames()
      assert((scene.geometry.taken, scene.images.taken, scene.tables.materials.numbers.taken) == taken && device.lifetimes.live.size == live)
      requireEqual(drawn(scene, view), before, "after two refusals")
      val window = GeometrySize.of(vertices = 4, indices = 6, lods = 1, hasColors = false, isWide = false)
      assert(isWorthLoading(scene, window, imageBytes = 256 * 256 * 4) && !isWorthLoading(scene, GeometrySize.of(large), 0) && !isWorthLoading(scene, window, 1 << 20))
      val image = TestParts.image(random, "a window", 256, 256)
      assert(scene.images.fits(image.levels.map(_.byteSize).sum) && scene.geometry.fits(GeometrySize.of(TestShapes.wall(2))))
      scene.add(scene.load(Model(TestShapes.wall(2), Material("wall", baseColorMap = TestParts.texture(image)))), TestScenes.at(0, 0, -3))
      assert(differing(drawn(scene, view), before).nonEmpty)
    }
  }

  deviceTest("where indices alone do not fit the refusal says so, and which share to change") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, vertexShare = 0.95)) { scene =>
      val mesh = TestParts.mesh(new Random(1), "net", vertexCount = 100, triangleCount = 9000, lods = 1)
      val refused = intercept[SceneLimitException](scene.load(Model(mesh, Material("net"))))
      val words = scene.geometry.room.words
      assert(refused.getMessage.contains(s"does not fit: 13500 words of indices and colours in a row, and at most $words are free so, of $words 0 are taken, " +
        "more by a smaller `vertexShare`. Close models"), refused.getMessage)
    }
  }

  deviceTest("an image whose texels fit and whose memory of the device does not is refused with that memory, and freed") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 100 * 100 * 4)) { scene =>
      val image = TestParts.image(new Random(1), "tile", 100, 100)
      val live = device.lifetimes.live.size
      val refused = intercept[SceneLimitException](scene.load(Model(TestShapes.wall(1), Material("tile", baseColorMap = TestParts.texture(image)))))
      assert(refused.what == "image 'tile'" && refused.bytes > 100 * 100 * 4)
      passFrames()
      assert(scene.images.taken == 0 && device.lifetimes.live.size == live && scene.geometry.taken == GeometrySize(0, 0, 1))
    }
  }

  deviceTest("an image whose texels do not fit is refused by their bytes") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 100 * 100 * 4 - 1)) { scene =>
      val material = Material("tile", baseColorMap = TestParts.texture(TestParts.image(new Random(1), "tile", 100, 100)))
      assert(intercept[SceneLimitException](scene.load(Model(TestShapes.wall(1), material))).bytes == 100 * 100 * 4)
    }
  }

  deviceTest("many threads that take and give in a pool nearly full are refused by name or have all of their ranges") {
    withScope { scope =>
      val pool = scope(new GeometryPool(glsl, SceneLimits(geometryBytes = SceneLimits.leastGeometryBytes)))
      val refused = new AtomicInteger
      val loaders = for (seed <- 0 until 8) yield {
        val random = new Random(seed)
        val meshes = ArraySeq.tabulate(50)(i => TestParts.mesh(random, s"$seed.$i", random.between(3, 400), lods = random.between(1, 4)))
        new VulkanTestThread(s"loader $seed")({
          for (_ <- 0 until 20; mesh <- meshes) {
            try pool.give(pool.take(mesh)) catch { case _: SceneLimitException => refused.incrementAndGet() }
          }
        })
      }
      while (loaders.exists(_.thread.isAlive)) device.queue.run("test/empty")(_ => ()).await()
      loaders.foreach(_.join())
      passFrames()
      assert(refused.get > 100 && refused.get < 8 * 20 * 50 && pool.taken == GeometrySize(0, 0, 1))
    }
  }

  deviceTest("a mesh that is changed for a live one, and a material given an image too large, are refused so too") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 1 << 20)) { scene =>
      val random = new Random(1)
      val flag = scene.live(TestShapes.wall(1), Material("cloth"), TestScenes.at(0, 0, 0))
      val before = drawn(scene, view)
      intercept[SceneLimitException](scene.live(TestParts.mesh(random, "sea", vertexCount = 30_000), Material("water"), TestScenes.at(0, 0, 0)))
      val painted = Material("cloth", baseColorMap = TestParts.texture(TestParts.image(random, "poster", 1024, 1024)))
      intercept[SceneLimitException](scene.change(flag.material, painted))
      assert(scene.roots.size == 1 && flag.material.value.baseColorMap == null)
      requireEqual(drawn(scene, view), before, "after two refusals")
      flag.close()
    }
  }

  deviceTest("the place of a closed mesh and of a closed image is told as returning, and free only when the frames that draw them are done") {
    withScope { scope =>
      withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 1 << 20)) { scene =>
        val random = new Random(1)
        def model(name: String): Model =
          Model(TestParts.mesh(random, name, vertexCount = 14_000), Material(name, baseColorMap = TestParts.texture(TestParts.image(random, name, 400, 400))))

        val leaving = model("leaving")
        val loaded = scene.load(leaving)
        val size = GeometrySize.of(leaving.root.parts(0).mesh)
        val imageBytes = scene.images.taken
        assert(!scene.geometry.fits(size) && !scene.images.fits(400 * 400 * 4) && scene.geometry.returning == GeometrySize.zero && scene.images.returning == 0)
        device.queue.flush().await()
        scope(new VulkanTestGate).holding {
          device.queue.run("test/draws")(_ => ())
          loaded.close()
          assert(scene.geometry.returning == size && scene.images.returning == imageBytes)
          for (_ <- 0 until 3) device.queue.run("test/next")(_ => ())
          val refused = intercept[SceneLimitException](scene.load(model("early")))
          assert(refused.getMessage.contains(s"${size.bytes} bytes come back when the frames that may read closed meshes are done"), refused.getMessage)
          assert(scene.geometry.returning == size && !scene.geometry.fits(size) && scene.images.taken == imageBytes)
          device.queue.flush()
        }
        passFrames()
        assert(scene.geometry.returning == GeometrySize.zero && scene.images.returning == 0 && scene.images.taken == 0)
        assert(scene.geometry.fits(size))
        scene.load(model("in time")).close()
      }
    }
  }

  deviceTest("loaders that race for the last room never get more than there is, and what they lose comes back") {
    withLimits(SceneLimits(geometryBytes = 1 << 20, imageBytes = 1 << 20)) { scene =>
      val loaded = new ConcurrentLinkedQueue[SceneModel]()
      val refused = new ConcurrentLinkedQueue[SceneLimitException]()
      val loaders = for (seed <- 0 until 4) yield {
        val random = new Random(seed)
        val models = ArraySeq.tabulate(40) { i =>
          Model(TestParts.mesh(random, s"$seed.$i", random.between(100, 3000), triangleCount = 900), Material(s"$i", baseColorMap = TestParts.texture(TestParts.image(random, s"$seed.$i", 128, 128))))
        }
        new VulkanTestThread(s"loader $seed")({
          for (model <- models) try loaded.add(scene.load(model)) catch { case e: SceneLimitException => refused.add(e) }
        })
      }
      while (loaders.exists(_.thread.isAlive)) device.queue.run("test/frame")(scene.tables.update(_)).await()
      loaders.foreach(_.join())
      passFrames(100)
      val all = loaded.toArray(Array.empty[SceneModel]).nn
      assert(all.length + refused.size == 160 && !refused.isEmpty && all.length > 10)
      assert(scene.images.taken <= scene.images.limit && scene.geometry.fill <= 1)
      val sizes = all.map(model => GeometrySize.of(model.model.root.parts(0).mesh))
      assert(scene.geometry.taken == sizes.fold(GeometrySize(0, 0, 1))(_ + _))
      assert(scene.images.taken == device.lifetimes.live.collect { case image: VulkanImage if image.label.startsWith("textures/") => image.allocatedBytes }.sum)
      all.foreach(_.close())
      passFrames(100)
      assert(scene.geometry.taken == GeometrySize(0, 0, 1) && scene.images.taken == 0)
    }
  }
}
