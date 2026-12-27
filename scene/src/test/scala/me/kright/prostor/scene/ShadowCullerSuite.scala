package me.kright.prostor.scene

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dMatrix4d, Pga3dViewMatrix4d}
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, TestCameras, Viewpoint}
import me.kright.prostor.model.{Material, MaterialState, Model}
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.scene.TestScenes.{at, cockpit, models}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class ShadowCullerSuite extends SceneCullingSuite {
  private val everything = Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(-1e5, -1e5, -1e5), Pga3dPoint(1e5, 1e5, 1e5)))

  private def withCullers(body: (SceneTables, SceneCuller, ShadowCuller) => Unit)(using VulkanDevice): Unit = withCuller { (tables, culler) =>
    withScope(scope => body(tables, culler, scope(new ShadowCuller(glsl))))
  }

  private def withLittleRoom(mostObjects: Int = 1 << 22, mostCommands: Int = 1 << 20)(body: (SceneTables, SceneCuller, ShadowCuller) => Unit)
                            (using VulkanDevice): Unit = withCuller { (tables, culler) =>
    withScope(scope => body(tables, culler, scope(new ShadowCuller(glsl, mostObjects, mostCommands))))
  }

  /** a map asked for */
  private case class Asked(clip: ArrayView2dFlat[Double], kind: ViewKind = ViewKind.Shadow, except: Int = -1, expected: Int = ShadowDraws.unknownCommands)

  private def cullShadows(culler: SceneCuller, shadows: ShadowCuller, viewpoint: Viewpoint, maps: Seq[Asked], owner: ShadowMapOwner = new ToldMaps)
                    (check: CulledShadows => Unit)(using VulkanDevice): Unit = withScope { scope =>
    var found: CulledShadows | Null = null
    device.queue.run("test/cull") { list =>
      val draws = shadows.begin(list, culler.select(list, viewpoint))
      for ((map, tag) <- maps.zipWithIndex) draws.add(map.clip, map.kind, owner, tag, map.expected, map.except)
      shadows.cull(list, draws)
      if (draws.rowCount > 0) found = new CulledShadows(scope, list, draws)
    }.await()
    shadows.tell()
    if (found != null) check(found.nn)
  }

  private def slotsOf(tables: SceneTables): Range = 0 until tables.objects.slots.end

  /** in doubles, none for what is too close to a border
   *
   * @param groups by slot, of those in a group that is asked about */
  private def isSeen(tables: SceneTables, slot: Int, map: Asked, viewpoint: Viewpoint, groups: Map[Int, Int]): Option[Boolean] = {
    val part = tables.objects.partAt(slot)
    if (part == null || part.material.value.state == MaterialState.Blended || map.kind == ViewKind.MovingShadow || groups.get(slot).contains(map.except)) Some(false)
    else {
      val sphere = tables.objects.sphere(slot)
      val center = sphere.center
      val nearPlane = Pga3dViewMatrix4d.clipPlanes(4)
      val others = Pga3dViewMatrix4d.clipPlanes.filter(_ != nearPlane).map(Pga3dMatrix4d.preimage(map.clip, _)).filter(_.bulkNorm > 0)
      val inside = others.map(plane => center v plane.normalizedByBulk).min + sphere.r
      Option.when(Math.abs(inside) > 1e-6 * ((center - viewpoint.origin).norm + sphere.r + 1))(inside > 0)
    }
  }

  deviceTest("owners are told of a list when the second one after it begins, no sooner on a fast GPU") {
    withCullers { (tables, culler, shadows) =>
      tables.objects.add(models(new Random(5), tables)(0), FlatArray.from(ArraySeq(at(0, 0, 0))))
      val viewpoint = cockpit(new Random(5), Pga3dPoint(0, 0, 0), displays = 1)
      val told = new ToldMaps
      shadows.isCounting = true
      for (tag <- 0 until 5) {
        device.queue.run("test/frame") { list =>
          for (part <- 0 to 1) {
            val draws = shadows.begin(list, culler.select(list, viewpoint))
            draws.add(everything, ViewKind.Shadow, told, 10 * tag + part)
            shadows.cull(list, draws)
          }
        }.await()
        assert(told.drawn.map(_.tag).toSeq == (0 until tag - 1).flatMap(i => Seq(10 * i, 10 * i + 1)))
        val counted = if (tag < 2) Seq.empty else Seq(s"map ${10 * tag - 20}", s"map ${10 * tag - 19}")
        assert(shadows.counts.map(_.name) == counted)
      }
    }
  }

  deviceTest("a frame clears and reads back what its own maps take, whatever lists before have made room for") {
    withCullers { (tables, culler, shadows) =>
      withScope { scope =>
        tables.objects.add(models(new Random(5), tables)(0), FlatArray.from(ArraySeq(at(0, 0, 0))))
        val viewpoint = cockpit(new Random(5), Pga3dPoint(0, 0, 0), displays = 1)
        val frames = scope(new VulkanFrames)

        def bytesFor(maps: Int): Long = {
          frames.await()
          frames.frame { list =>
            val draws = shadows.begin(list, culler.select(list, viewpoint))
            for (tag <- 0 until maps) draws.add(everything, ViewKind.Shadow, new ToldMaps, tag)
            shadows.cull(list, draws)
          }
          device.queue.flush().await()
          VulkanReport.of(frames.history.completed.nn).rows.map(_.bytes).sum
        }

        // the first one uploads what is in the scene
        bytesFor(maps = 2)
        val few = bytesFor(maps = 2)
        assert(bytesFor(maps = 100) > 10 * few)
        assert(bytesFor(maps = 2) == few)
      }
    }
  }

  deviceTest("random things in maps of the sun and of lamps, of all kinds, some without a group: against the CPU") {
    withCullers { (tables, culler, shadows) =>
      val random = new Random(1)
      val center = Pga3dPoint(300_000, 50, -700_000)
      val of = models(random, tables) :+ tables.load(Model(TestParts.mesh(random, "glass"), Material("glass", MaterialState.Blended)))
      val roots = ArraySeq.fill(150) {
        val places = ArraySeq.fill(1 + random.nextInt(100)) {
          val place = center + TestCameras.vector(random, 500)
          at(place.x, place.y, place.z, scale = random.between(0.5, 3.0))
        }
        tables.objects.add(of(random.nextInt(of.size)), FlatArray.from(places))
      }
      roots.take(20).foreach(tables.objects.remove)
      val groups = roots.slice(20, 23).flatMap { root =>
        slotsOf(tables).filter(slot => Option(tables.objects.partAt(slot)).exists(_.node eq root)).zipWithIndex.map((slot, i) => slot -> (tables.objects.separate(root) + i))
      }.toMap
      val viewpoint = cockpit(random, center, displays = 1)

      val maps = ArraySeq.tabulate(150) { i =>
        val eye = center + TestCameras.vector(random, 300)
        val (forward, up) = (TestCameras.vector(random, 1), TestCameras.vector(random, 1))
        val clip =
          if (i % 2 == 0) Camera(eye, forward, up, Camera(at(0, 0, 0).pose, fovY = random.between(0.3, 2.6), aspect = 1).window).toClip(Pga3dPoint(0, 0, 0))
          else {
            val half = random.between(5.0, 300.0)
            Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(-half, -half, -4 * half), Pga3dPoint(half, half, 0))) * Pga3dViewMatrix4d.view(eye, forward, up)
          }
        Asked(clip,
          kind = if (i % 10 == 9) ViewKind.MovingShadow else if (i % 3 == 0) ViewKind.StillShadow else ViewKind.Shadow,
          except = if (i % 4 == 0) groups.values.toSeq(random.nextInt(groups.size)) else -1)
      }
      cullShadows(culler, shadows, viewpoint, maps)(_ => ())
      val told = new ToldMaps
      cullShadows(culler, shadows, viewpoint, maps, told) { found =>
        var unsure = 0
        var leftOut = 0
        for ((map, i) <- maps.zipWithIndex) {
          val drawn = found.of(i)
          val objects = drawn.flatMap(_.objects)
          assert(objects.distinct.size == objects.size, s"a thing twice in the map $i")
          val seen = objects.toSet
          for (slot <- slotsOf(tables)) {
            val expected = isSeen(tables, slot, map, viewpoint, groups)
            if (expected.isEmpty) unsure += 1
            else assert(expected.contains(seen(slot)), s"the thing $slot in the map $i, $map")
            if (expected != isSeen(tables, slot, map.copy(except = -1), viewpoint, groups)) leftOut += 1
          }
          requireVersions(tables, found, drawn)
          assert(told.drawn(i) == ToldMap(i, drawn.size, isWhole = true))
        }
        info(s"${maps.indices.map(found.of(_).map(_.objects.size).sum).sum} things in ${told.drawn.map(_.commands).sum} commands")
        assert(unsure < 20 && leftOut > 3)
      }
    }
  }

  /** a command is of one version, that of its objects at one sample a pixel, and as few as may be */
  private def requireVersions(tables: SceneTables, found: CulledShadows, drawn: Seq[(command: DrawIndexed, objects: Seq[Int])]): Unit = {
    for ((command, objects) <- drawn; slot <- objects) {
      val part = tables.objects.partAt(slot).nn
      val chosen = found.chosen(slot)
      val lod = part.mesh.mesh.lods(chosen.version - part.mesh.firstVersion + (if (chosen.eighths >= 4) 1 else 0))
      assert(command.copy(instanceCount = 0, firstInstance = 0) == DrawIndexed(lod.indexCount, 0, part.mesh.firstIndex + lod.firstIndex, part.mesh.firstVertex, 0))
    }
    val sameDraw = drawn.map(of => (of.objects.head / 64, of.command.firstIndex, tables.objects.partAt(of.objects.head).nn.material))
    assert(sameDraw.distinct.size == sameDraw.size, "two commands draw what one could")
  }

  deviceTest("commands without room are told and not drawn, and there is room for them the next time") {
    withLittleRoom(mostCommands = 0) { (tables, culler, shadows) =>
      val random = new Random(2)
      for (model <- models(random, tables)) tables.objects.add(model, TestParts.placements(random, 1200))
      val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
      val told = new ToldMaps
      cullShadows(culler, shadows, viewpoint, Seq(Asked(everything, expected = 0), Asked(everything)), told) { found =>
        assert(found.of(0).size < found.of(1).size)
        assert(found.of(1).flatMap(_.objects).sorted == slotsOf(tables), "commands of the map without room are among those of the other")
      }
      assert(told.drawn.map(_.isWhole) == Seq(false, true) && told.drawn(0).commands == told.drawn(1).commands)

      val again = new ToldMaps
      cullShadows(culler, shadows, viewpoint, Seq(Asked(everything, expected = told.drawn(0).commands)), again) { found =>
        assert(found.of(0).flatMap(_.objects).toSet == slotsOf(tables).toSet)
      }
      assert(again.drawn.toSeq == Seq(ToldMap(0, told.drawn(0).commands, isWhole = true)))
    }
  }

  deviceTest("objects without room are told by the map, no command draws garbage, and there is room for them the next time") {
    withLittleRoom(mostObjects = 1 << 16) { (tables, culler, shadows) =>
      val random = new Random(3)
      tables.objects.add(models(random, tables)(0), TestParts.placements(random, 40_000))
      val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
      val maps = Seq.fill(3)(Asked(everything))
      val (first, second) = (new ToldMaps, new ToldMaps)
      cullShadows(culler, shadows, viewpoint, maps, first) { found =>
        val drawn = maps.indices.flatMap(found.of(_).flatMap(_.objects))
        assert(drawn.size <= 65536 && drawn.size > 65536 - 64 * maps.size && drawn.forall(slotsOf(tables).contains))
      }
      assert(first.drawn.exists(!_.isWhole) && shadows.objectRoom >= 120_000)
      cullShadows(culler, shadows, viewpoint, maps, second) { found =>
        for (i <- maps.indices) assert(found.of(i).flatMap(_.objects).toSet == slotsOf(tables).toSet)
      }
      assert(second.drawn.forall(_.isWhole))
    }
  }

  deviceTest("the first list has room for all things in all maps of the sun, more than 65 536 in each, though nothing is expected") {
    withCullers { (tables, culler, shadows) =>
      val random = new Random(5)
      for (model <- models(random, tables).take(2)) tables.objects.add(model, TestParts.placements(random, 40_000))
      val all = slotsOf(tables).toSet
      assert(all.size > 65_536)
      val told = new ToldMaps
      cullShadows(culler, shadows, cockpit(random, Pga3dPoint(0, 0, 0), displays = 1), Seq.fill(7)(Asked(everything, expected = 0)), told) { found =>
        for (i <- 0 until 7) assert(found.of(i).flatMap(_.objects).toSet == all)
      }
      assert(told.drawn.size == 7 && told.drawn.forall(_.isWhole))
    }
  }

  deviceTest("as many maps as there may be, each with one thing of its own; one more is refused") {
    withCullers { (tables, culler, shadows) =>
      val model = models(new Random(4), tables)(0)
      tables.objects.add(model, FlatArray.from(ArraySeq.tabulate(ShadowDraws.mostViews)(i => at(100 * i, 0, 0))))
      val viewpoint = cockpit(new Random(4), Pga3dPoint(0, 0, 0), displays = 1)
      val maps = ArraySeq.tabulate(ShadowDraws.mostViews) { i =>
        Asked(Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(100 * i, 0, 0)).expand(20)))
      }
      cullShadows(culler, shadows, viewpoint, maps)(found => for (i <- maps.indices) assert(found.of(i).flatMap(_.objects) == Seq(i)))
      val refused = intercept[IllegalStateException](cullShadows(culler, shadows, viewpoint, maps :+ maps.head)(_ => ()))
      assert(refused.getMessage.nn.contains("begin another"))
    }
  }

  deviceTest("maps are counted when somebody asks for it: objects, commands and triangles of the last list that drew any") {
    withLittleRoom(mostCommands = 0) { (tables, culler, shadows) =>
      val random = new Random(7)
      for (model <- models(random, tables)) tables.objects.add(model, TestParts.placements(random, 1200))
      val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
      val near = Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(0, 0, 0)).expand(40))
      cullShadows(culler, shadows, viewpoint, Seq(Asked(near), Asked(everything)))(_ => ())
      assert(shadows.counts.isEmpty)

      shadows.isCounting = true
      for (maps <- Seq(Seq(Asked(near), Asked(everything), Asked(near, kind = ViewKind.MovingShadow)), Seq(Asked(everything)))) {
        cullShadows(culler, shadows, viewpoint, maps) { found =>
          assert(shadows.counts.map(_.name) == maps.indices.map(tag => s"map $tag") && shadows.counts.forall(_.isWhole))
          for ((map, i) <- shadows.counts.zipWithIndex) {
            val drawn = found.of(i)
            assert(map.commands == drawn.size && map.objects == drawn.map(_.objects.size).sum && map.kind == maps(i).kind)
            assert(map.triangles == drawn.map(of => of.command.indexCount.toLong / 3 * of.command.instanceCount).sum)
          }
          assert(shadows.counts.map(_.objects).max == slotsOf(tables).size)
        }
      }
      cullShadows(culler, shadows, viewpoint, Seq(Asked(everything, expected = 0)))(_ => ())
      assert(!shadows.counts.head.isWhole && shadows.counts.head.toString.endsWith("and there was no room for more"))
      val before = shadows.counts
      shadows.isCounting = false
      cullShadows(culler, shadows, viewpoint, Seq(Asked(near)))(_ => ())
      assert(shadows.counts == before)
    }
  }

  deviceTest("a thing whose vertices move casts as far as they reach") {
    withScope { scope =>
      val tables = scope(new SceneTables(glsl, small, ArraySeq(TestTypes.swinging)))
      val mesh = TestParts.mesh(new Random(6), "ball")
      val ball = mesh.sphere
      val still = tables.load(Model(mesh, Material("still")))
      val swinging = tables.load(Model(mesh, Material("swinging", slot = TestTypes.swingingSlot(0.1))))
      val reach = TestTypes.swinging.reach
      for (model <- ArraySeq(still, swinging); beyond <- ArraySeq(-0.5, 0.5, 1.5)) {
        tables.objects.add(model, FlatArray.from(ArraySeq(at(10 + ball.r + beyond * reach - ball.center.x, 0, 0))))
      }
      val clip = Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(-10, -10, -10), Pga3dPoint(10, 10, 10)))
      val viewpoint = cockpit(new Random(5), Pga3dPoint(0, 0, 0), displays = 1)
      cullShadows(scope(new SceneCuller(tables, lods, glsl)), scope(new ShadowCuller(glsl)), viewpoint, Seq(Asked(clip))) { found =>
        assert(found.of(0).flatMap(_.objects).sorted == Seq(0, 3, 4))
      }
    }
  }

  deviceTest("owners are told in the order of lists, of one that was given up too, and of a scene without things") {
    withCullers { (tables, culler, shadows) =>
      val told = new ToldMaps
      val viewpoint = cockpit(new Random(5), Pga3dPoint(0, 0, 0), displays = 1)
      cullShadows(culler, shadows, viewpoint, Seq(Asked(everything)), told)(_ => ())
      assert(told.drawn.toSeq == Seq(ToldMap(0, commands = 0, isWhole = true)))

      tables.objects.add(models(new Random(5), tables)(0), FlatArray.from(ArraySeq(at(0, 0, 0))))
      def record(list: VulkanCommandList, tag: Int): Unit = {
        val draws = shadows.begin(list, culler.select(list, viewpoint))
        draws.add(everything, ViewKind.Shadow, told, tag)
        shadows.cull(list, draws)
      }

      intercept[NoSuchElementException](device.queue.run("test/given up") { list =>
        record(list, tag = 7)
        throw new NoSuchElementException
      })
      device.queue.run("test/two in a list") { list =>
        record(list, tag = 8)
        record(list, tag = 9)
      }.await()
      shadows.tell()
      assert(told.drawn.toSeq == Seq(ToldMap(0, 0, true), ToldMap(8, 1, true), ToldMap(9, 1, true)))
    }
  }
}

class ShadowCullerWithoutCountSuite extends ShadowCullerSuite, WithoutDrawCount
