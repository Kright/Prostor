package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dConvexVolume
import me.kright.prostor.view.Camera
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.scene.TestScenes.{at, cockpit, models, stand}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** Selections and draws of many lists, of scenes that change. */
class SceneCullerListsSuite extends SceneCullingSuite {
  private val zero = Pga3dPoint(0, 0, 0)

  private def somewhere(random: Random): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(1 + random.nextInt(200)) {
    TestParts.placement(random)
  })

  private def bucketOf(root: SceneNode): Int = root.parts.head.bucket

  deviceTest("a scene that is empty, has only holes, loses all objects of a bucket and gets more than the buffers had") {
    withCuller { (tables, culler) =>
      val random = new Random(1)
      val viewpoint = cockpit(random, zero, displays = 3)
      assert(culled(culler, viewpoint).rows.isEmpty)

      val of = models(random, tables)
      assert(culled(culler, viewpoint).rows.isEmpty)
      val roots = of.map(tables.objects.add(_, somewhere(random)))
      requireRight(tables, culled(culler, viewpoint))

      val gone = bucketOf(roots(0))
      roots.filter(bucketOf(_) == gone).foreach(tables.objects.remove)
      val without = culled(culler, viewpoint)
      requireRight(tables, without)
      assert(without.rows.nonEmpty && without.rows.forall(_.bucket != gone))

      roots.filter(bucketOf(_) != gone).foreach(tables.objects.remove)
      assert(culled(culler, viewpoint).rows.isEmpty)

      tables.objects.add(of(1), TestParts.placements(random, 300_000))
      tables.objects.add(of(0), somewhere(random))
      val many = culled(culler, viewpoint)
      assert(many.chosen.size > 300_000)
      requireRight(tables, many)
    }
  }

  deviceTest("frames in flight and lists given up, while objects come, move and go: each list has what the scene was when it was recorded") {
    withCuller { (tables, culler) =>
      val random = new Random(2)
      val of = models(random, tables)
      val roots = ArrayBuffer[SceneNode]()
      for (round <- 0 until 40) withScope { scope =>
        for (_ <- 0 until random.nextInt(4)) roots += tables.objects.add(of(random.nextInt(of.size)), somewhere(random))
        if (roots.nonEmpty && random.nextInt(3) == 0) tables.objects.remove(roots.remove(random.nextInt(roots.size)))
        for (root <- roots if random.nextInt(4) == 0) tables.objects.moves.move(root, 0, TestParts.placement(random))

        def recorded(): (VulkanCommandList, CulledReadback) = {
          val viewpoint = cockpit(random, zero, displays = 1 + random.nextInt(3))
          val list = device.queue.begin("test/cull")
          val seen = culler.select(list, viewpoint)
          val views = CullView.ofDisplays(viewpoint)
          val readback = new CulledReadback(scope, list, seen, culler.cull(list, seen, views, samples = 4), views)
          list.end()
          (list, readback)
        }

        if (random.nextInt(3) == 0) recorded()._1.close()
        if (random.nextInt(3) == 0) intercept[IllegalStateException](device.queue.run("test/broken") { list =>
          culler.select(list, cockpit(random, zero, displays = 1))
          throw new IllegalStateException("broken")
        })
        val lists = ArraySeq.fill(3)(recorded())
        lists.foreach((list, _) => device.queue.submit(list))
        lists.foreach((_, readback) => requireRight(tables, readback.await()))
      }
    }
  }

  deviceTest("two selections of one list, and two sets of draws of the first, do not disturb each other") {
    withCuller { (tables, culler) =>
      val random = new Random(3)
      models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 200)))
      val (near, far) = (cockpit(random, zero, displays = 2), cockpit(random, Pga3dPoint(0, 0, 3000), displays = 1))
      val mirror = ArraySeq(CullView(Camera(TestParts.motor(random), fovY = 2, aspect = 1).volume(near.origin), list = 0, ViewKind.Mirror))
      withScope { scope =>
        var readbacks = Seq.empty[CulledReadback]
        device.queue.run("test/cull") { list =>
          val seen = culler.select(list, near)
          val other = culler.select(list, far)
          val (views, otherViews) = (CullView.ofDisplays(near), CullView.ofDisplays(far))
          val draws = culler.cull(list, seen, views, samples = 4)
          val otherDraws = culler.cull(list, other, otherViews, samples = 1)
          val mirrored = culler.cull(list, seen, mirror, samples = 2)
          readbacks = Seq(new CulledReadback(scope, list, seen, draws, views), new CulledReadback(scope, list, other, otherDraws, otherViews),
            new CulledReadback(scope, list, seen, mirrored, mirror))
        }
        val Seq(ofNear, ofFar, ofMirror) = readbacks.map(_.await()): @unchecked
        requireRight(tables, ofNear)
        requireRight(tables, ofFar)
        new CulledReference(tables, lods, ofMirror).requireLists(hasCount)
        assert(ofNear.chosen == ofMirror.chosen && ofNear.chosen != ofFar.chosen)
        assert(ofMirror.drawnIn(0, hasCount).nonEmpty && ofMirror.drawnIn(0, hasCount) != ofNear.drawnIn(0, hasCount))
      }
    }
  }

  deviceTest("a loader makes the buffers longer between the steps of a list") {
    withCuller { (tables, culler) =>
      val random = new Random(4)
      models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 100)))
      val viewpoint = cockpit(random, zero, displays = 2)
      val views = CullView.ofDisplays(viewpoint)

      def grow(): Unit = {
        val before = tables.geometry.versions.count
        while (tables.geometry.versions.count == before) tables.load(Model(TestParts.mesh(random, "loaded", lods = 4), Material("loaded")))
        tables.objects.bounds.reserve(tables.objects.bounds.count + 1)
      }

      withScope { scope =>
        var readback: CulledReadback | Null = null
        device.queue.run("test/cull") { list =>
          grow()
          val seen = culler.select(list, viewpoint)
          grow()
          readback = new CulledReadback(scope, list, seen, culler.cull(list, seen, views, samples = 4), views)
          grow()
        }
        requireRight(tables, readback.nn.await())
        requireRight(tables, culled(culler, viewpoint))
      }
    }
  }

  deviceTest("an object is seen in the kinds of views its node names") {
    withCuller { (tables, culler) =>
      val random = new Random(5)
      val model = models(random, tables)(0)
      val everywhere = Pga3dConvexVolume(ArraySeq.empty)
      for (kind <- ViewKind.values) {
        val part = stand(tables, model, at(0, 0, 0)).parts.head
        part.chain = ObjectBounds.chain(part.mesh.firstVersion, part.bucket, kind.bit)
      }
      stand(tables, model, at(0, 0, 0))
      val views = ViewKind.values.to(ArraySeq).map(kind => CullView(everywhere, list = kind.ordinal, kind))
      withScope { scope =>
        var readback: CulledReadback | Null = null
        device.queue.run("test/cull") { list =>
          val seen = culler.select(list, cockpit(random, zero, displays = 1))
          readback = new CulledReadback(scope, list, seen, culler.cull(list, seen, views, samples = 1), views)
        }
        val found = readback.nn.await()
        // nobody tracks what moves, so nothing does
        val kindsOfObjects = (ViewKind.values.map(_.bit) :+ ViewKind.all).map(_ & ~ViewKind.MovingShadow.bit)
        for (kind <- ViewKind.values) {
          assert(found.drawnIn(kind.ordinal, hasCount).toSet == kindsOfObjects.indices.filter(i => (kindsOfObjects(i) & kind.bit) != 0).toSet)
        }
      }
    }
  }

  deviceTest("a rule of one's own: past the last version is the last one, below the first the first") {
    withTables { tables =>
      withScope { scope =>
        val rule = new OneVersion(0)
        val culler = scope(new SceneCuller(tables, rule, glsl))
        val random = new Random(6)
        models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 10)))
        val viewpoint = cockpit(random, zero, displays = 1)
        val eighthsOfWanted = ArraySeq(0.0 -> 0, 1.0 -> 8, 1.25 -> 10, 2.999 -> 23, 3.0 -> 24, 3.5 -> 24, 1e9 -> 24, -1.5 -> 0,
          Double.PositiveInfinity -> 24)
        for ((wanted, expected) <- eighthsOfWanted) {
          rule.wanted = wanted
          val found = culled(culler, viewpoint)
          for ((chosen, slot) <- found.chosen.zipWithIndex) {
            val mesh = tables.objects.partAt(slot).nn.mesh
            val versions = mesh.mesh.lods.size
            val eighths = (chosen.version - mesh.firstVersion) * 8 + chosen.eighths
            assert(eighths == Math.min(expected, (versions - 1) * 8), s"$wanted of $versions versions")
          }
        }
      }
    }
  }

  deviceTest("a warm culler has as many buffers as there are lists in flight, when some are given up too") {
    withCuller { (tables, culler) =>
      val random = new Random(7)
      models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 10)))
      val viewpoint = cockpit(random, zero, displays = 3)
      culled(culler, viewpoint)
      val before = device.lifetimes.live.size
      for (_ <- 0 until 10) {
        culled(culler, viewpoint)
        withScope { scope =>
          val list = scope(device.queue.begin("test/given up"))
          culler.cull(list, culler.select(list, viewpoint), CullView.ofDisplays(viewpoint), samples = 4)
        }
      }
      assert(device.lifetimes.live.size == before)
    }
  }

  deviceTest("what the GPU has not done with is not given to the next list") {
    withCuller { (tables, culler) =>
      val random = new Random(10)
      tables.objects.add(models(random, tables)(0), TestParts.placements(random, 100))
      val viewpoint = cockpit(random, zero, displays = 3)
      culled(culler, viewpoint)
      val sent = ArrayBuffer[AnyRef]()
      Using.resource(new VulkanTestGate) { gate =>
        gate.holding {
          for (_ <- 0 until 10) device.queue.run("test/held") { list =>
            val seen = culler.select(list, viewpoint)
            val draws = ArraySeq.fill(2)(culler.cull(list, seen, CullView.ofDisplays(viewpoint), samples = 4))
            for (made <- seen +: draws) {
              assert(!sent.exists(_ eq made))
              sent += made
            }
          }
        }
        device.queue.flush().await()
      }
    }
  }

  deviceTest("what cannot be culled is refused by name") {
    withCuller { (tables, culler) =>
      val random = new Random(8)
      val model = models(random, tables)(0)
      val root = stand(tables, model, at(0, 0, 0))
      val viewpoint = cockpit(random, zero, displays = 1)
      val views = CullView.ofDisplays(viewpoint)

      def refused(body: => Unit): String = intercept[RuntimeException](body).getMessage

      var old: SceneSelection | Null = null
      device.queue.run("test/first")(list => old = culler.select(list, viewpoint))
      device.queue.run("test/second") { list =>
        assert(refused(culler.cull(list, old.nn, views, samples = 4)) ==
          "the list \"test/second\" culls a selection of another list, or of one that is submitted or given up")
        val seen = culler.select(list, viewpoint)
        assert(refused(culler.cull(list, seen, views, samples = 3)) == "a picture of 3 samples a pixel is culled for, 1, 2, 4 or 8 are possible")
        assert(refused(culler.cull(list, seen, ArraySeq.empty, samples = 1)) == "culling without a view")
        assert(refused(culler.cull(list, seen, views.map(_.copy(list = 32)), samples = 1)) ==
          "a view goes into the list 32, and one set of draws has 32: cull the rest by another call")

        culler.select(list, viewpoint)
        culler.cull(list, seen, views, samples = 4)
        tables.objects.moves.move(root, at(1, 0, 0))
        culler.select(list, viewpoint)
        assert(refused(culler.cull(list, seen, views, samples = 4)) == "the list \"test/second\" culls a selection after a later one that has " +
          "brought changes of the scene: what looks at a selection is culled before the next `select`")
      }
    }
    SceneCuller.requireRoom(objects = 1 << 21, lists = 32)
    assert(intercept[IllegalArgumentException](SceneCuller.requireRoom(objects = (1 << 21) + 1, lists = 32)).getMessage ==
      "2097153 objects in 32 lists: one set of draws has 67108864 places, cull the views by several calls")
  }

  deviceTest("lists that select are submitted in the order of their selections, and one given up takes the later ones with it") {
    withCuller { (tables, culler) =>
      val random = new Random(11)
      models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 10)))
      val viewpoint = cockpit(random, zero, displays = 1)
      val lists = ArraySeq("first", "second", "third").map(label => device.queue.record(label)(culler.select(_, viewpoint)))

      def refused(list: VulkanCommandList): String = intercept[IllegalStateException](device.queue.submit(list)).getMessage

      assert(refused(lists(1)) == "the list \"second\" counts on the list \"first\", which is not submitted before it")
      device.queue.submit(lists(0))
      lists(1).close()
      assert(refused(lists(2)) == "the list \"third\" counts on the list \"second\", which was given up: it is to be given up too")
      lists(2).close()
      requireRight(tables, culled(culler, viewpoint))
    }
  }

  deviceTest("another list changes the scene while this one culls") {
    withCuller { (tables, culler) =>
      val random = new Random(9)
      models(random, tables).foreach(tables.objects.add(_, TestParts.placements(random, 10)))
      val viewpoint = cockpit(random, zero, displays = 1)
      val views = CullView.ofDisplays(viewpoint)
      withScope { scope =>
        val before = culled(culler, viewpoint)
        val first = device.queue.begin("test/first")
        val seen = culler.select(first, viewpoint)
        stand(tables, models(random, tables)(0), at(0, 0, 0))
        val second = device.queue.begin("test/second")
        culler.select(second, viewpoint)
        second.end()
        val readback = new CulledReadback(scope, first, seen, culler.cull(first, seen, views, samples = 4), views)
        first.end()
        device.queue.submit(first, second)
        val found = readback.await()
        assert(found.rows.map(_.shown(hasCount)) == before.rows.map(_.shown(hasCount)))
        assert(found.drawnIn(0, hasCount) == before.drawnIn(0, hasCount))
      }
    }
  }
}
