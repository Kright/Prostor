package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LiveMeshSuite extends SceneSuite, ReadmeListings {
  private val zero = Pga3dPoint(0, 0, 0)
  private val cloth = Material("cloth", baseColor = LinearColor(0.7, 0.1, 0.05), doubleSided = true)

  /** what an ordinary mesh of the same vertices looks like there */
  private def still(draws: PlainDraws, flag: LiveMesh, viewpoint: Viewpoint, samples: Int = 4)(using VulkanDevice): HdrTestPixels = {
    val mesh = LiveMesh.copyOf(flag.node.parts(0).mesh.mesh)
    withPicture(viewpoint, samples) { picture =>
      draws.prepare(picture.colorOverDepth.targets)
      device.queue.run("test/still")(draws.draw(_, viewpoint, picture, ArraySeq(draws.thing(mesh, flag.material.value, flag.node.inWorld()))))
      HdrTestPixels.of(picture)
    }
  }

  for (samples <- ArraySeq(1, 4)) deviceTest(s"a flag that waves is, frame by frame, a mesh of those vertices, $samples samples a pixel; it is flat until it is updated") {
    withScene(daylight, new OneVersion(0)) { scene =>
      withDraws(daylight) { draws =>
        withScope { scope =>
          val pole = scene.add(at(0.5, 0, 5, scale = 1.5), "pole")
          val flag = scope(scene.live(TestFlag.mesh, cloth, at(0.2, 0, 0), under = pole))
          val viewpoint = looking(zero, 320, 200)
          val flat = drawn(scene, viewpoint, samples)
          requireEqual(flat, still(draws, flag, viewpoint, samples), "flat")
          TestFlag.wave(flag, height = 0.2, phase = 0)
          requireEqual(drawn(scene, viewpoint, samples), flat, "written and not updated")

          var before = flat
          for (i <- 0 until 4) {
            TestFlag.wave(flag, height = 0.2, phase = i)
            scene.update(flag)
            scene.move(pole, at(0.5 - 0.1 * i, 0, 5).pose)
            val seen = drawn(scene, viewpoint, samples)
            requireEqual(seen, still(draws, flag, viewpoint, samples), s"wave $i")
            assert(differing(seen, before).size > 1000)
            before = seen
          }
          if (samples == 4) before.save("flag")
        }
      }
    }
  }

  deviceTest("colours that are written are seen after the update, and the mesh they came from keeps its own") {
    withScene(daylight, new OneVersion(0)) { scene =>
      withDraws(daylight) { draws =>
        withScope { scope =>
          val mesh = MeshShapes.manyColored(TestFlag.mesh)
          val first = mesh.colors.nn.color(0)
          val flag = scope(scene.live(mesh, cloth, at(0.2, 0, 5)))
          val viewpoint = looking(zero, 320, 200)
          val before = drawn(scene, viewpoint)
          val colors = flag.colors.nn
          for (i <- 0 until colors.size) colors.set(i, LinearColor(0.1, i % 7 / 7.0, 0.9), alpha = 1)
          scene.update(flag)
          val seen = drawn(scene, viewpoint)
          requireEqual(seen, still(draws, flag, viewpoint), "written")
          assert(differing(seen, before).size > 1000)
          assert(mesh.colors.nn.color(0) == first && scope(scene.live(TestFlag.mesh, cloth, at(9, 0, 5))).colors == null)
        }
      }
    }
  }

  deviceTest("a wave moves its bounds: vertices that go before the camera are seen, those that leave are not drawn, and its place is that of the node") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val sheet = scope(scene.live(TestShapes.wall(1), glowing("sheet"), at(0, 0, -10, scale = 2)))
        val rest = ArraySeq.tabulate(4)(sheet.positions(_))
        val viewpoint = looking(zero, 64, 64)
        val slot = sheet.node.parts(0).firstSlot

        def shift(by: Pga3dVector): Unit = {
          for (i <- 0 until 4) sheet.positions(i) = rest(i) + by
          scene.update(sheet)
        }

        def commands: Int = withScope { scope =>
          val views = CullView.ofDisplays(viewpoint)
          var readback: CulledReadback | Null = null
          device.queue.run("test/cull") { list =>
            val seen = scene.select(list, viewpoint)
            readback = new CulledReadback(scope, list, seen, scene.culler.cull(list, seen, views, samples = 4), views)
          }
          readback.nn.await().rows.flatMap(_.shown(device.has(VulkanFeature.DrawIndirectCount))).map(_.instanceCount).sum
        }

        assert(drawn(scene, viewpoint).nits(32, 32).r == 0 && commands == 0)
        shift(Pga3dVector(0, 0, 8))
        assert(drawn(scene, viewpoint).nits(32, 32).r > 0.99 * glow && commands == 1)
        val sphere = scene.tables.objects.sphere(slot)
        assert((sphere.center - Pga3dPoint(0, 0, 6)).norm < 1e-6 && Math.abs(sphere.r - Math.sqrt(2)) < 1e-6)
        val bounds = records(scene.tables.objects.bounds, slot, 1).head
        assert(bounds.metres.z == 6 && Math.abs(bounds.radius - Math.sqrt(2)) < 1e-6)

        shift(Pga3dVector(0, 0, 1))
        assert(drawn(scene, viewpoint).nits(32, 32).r == 0 && commands == 0)
        scene.move(sheet.node, at(0, 0, 3).pose)
        assert(drawn(scene, viewpoint).nits(32, 32).r > 0.99 * glow)
        scene.show(sheet.node, isShown = false)
        shift(Pga3dVector(0, 0, 2))
        assert(drawn(scene, viewpoint).nits(32, 32).r == 0)
      }
    }
  }

  test("the example of a live mesh is that of the README") {
    requireListed("scene.live(cloth")
  }

  private def waveAt(x: Double, seconds: Double) = (metres = 0.2 * Math.sin(5 * x + seconds), slope = Math.cos(5 * x + seconds))

  deviceTest("a flag on a pole waves") {
    withScene(daylight, new OneVersion(0)) { scene =>
      withScope { scope =>
        val cloth = TestShapes.wall(2, cells = 40)
        val red = Material("red", baseColor = LinearColor(0.7, 0.1, 0.05))
        val pole = at(0, 0, 5).pose
        val flag = scope(scene.live(cloth, red, pole))

        def frame(seconds: Double): HdrTestPixels = {
          for (i <- FastRange(flag.positions.size)) {
            val height = waveAt(flag.positions.x(i), seconds)
            flag.positions.set(i, flag.positions.x(i), flag.positions.y(i), height.metres)
            flag.surface.setNormal(i, height.slope, 0, -1)
          }
          scene.update(flag)
          drawn(scene, looking(zero, 64, 40))
        }

        assert(differing(frame(0), frame(0.5)).size > 100)
      }
    }
  }

  deviceTest("frames in flight keep the vertices of their select, a frame given up leaves its vertices to the next, and loaders make the buffers longer meanwhile") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val viewpoint = looking(zero, 256, 64)
        val lamps = ArraySeq.fill(2)(scope(scene.live(TestShapes.wall(1), glowing("lamp"), at(0, 0, 10).pose)))
        val rest = ArraySeq.tabulate(4)(lamps(0).positions(_))
        val pictures = ArraySeq.fill(6)(scope(new HdrPicture("test", 256, 64)))

        def shift(lamp: Int, x: Double): Unit = {
          for (i <- 0 until 4) lamps(lamp).positions(i) = rest(i) + Pga3dVector(x, 0, 0)
          scene.update(lamps(lamp))
        }

        def lit(picture: HdrPicture): ArraySeq[Double] = {
          val seen = HdrTestPixels.of(picture)
          ArraySeq(-4.5, -3.0, -1.5, 0.0, 1.5, 3.0, 4.5).filter { x =>
            val pixel = TestCameras.pictured(viewpoint.groups(0).cameras(0), Pga3dPoint(x, 0, 10))
            seen.nits((pixel.x * 256).toInt, 32).r > 0.9 * glow
          }
        }

        device.queue.flush().await()
        scope(new VulkanTestGate).holding {
          for (i <- 0 until 4) {
            shift(0, 1.5 * i - 3)
            if (i == 2) shift(1, 4.5)
            if (i > 0) scene.load(Model(TestShapes.sphere(rings = 4 << i), glowing(s"more $i")))
            device.queue.run(s"test/frame $i")(draw(_, scene, viewpoint, pictures(i)))
          }
          shift(0, 3)
          device.queue.record("test/unwanted")(draw(_, scene, viewpoint, pictures(4))).close()
          scene.load(Model(TestShapes.sphere(rings = 50), glowing("more")))
          device.queue.run("test/after")(draw(_, scene, viewpoint, pictures(4)))
          val list = device.queue.record("test/nothing new")(draw(_, scene, viewpoint, pictures(5)))
          device.queue.submit(list)
          val copied = (0 until list.record.rowCount).filter(list.record.kindOf(_) == VulkanRowKind.Copy).map(list.record.labelOf)
          assert(copied == Seq("scene/commands"))
        }
        assert(pictures.map(lit) == ArraySeq(ArraySeq(-3.0, 0.0), ArraySeq(-1.5, 0.0), ArraySeq(0.0, 4.5), ArraySeq(1.5, 4.5), ArraySeq(3.0, 4.5), ArraySeq(3.0, 4.5)))
      }
    }
  }

  deviceTest("each live mesh has vertices of its own and the finest version, its source may be freed, and all it took comes back when it is closed") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val geometry = scene.tables.geometry
        val taken = () => (geometry.vertexNumbers.taken, geometry.wordNumbers.taken, geometry.versionNumbers.taken, scene.tables.materials.numbers.taken)
        val before = taken()
        val live = Using.resource(Arena.ofShared()) { memory =>
          val random = new scala.util.Random(1)
          val mesh = TestParts.mesh(random, "tyre", lods = 3, isColored = true)(using memory)
          ArraySeq.fill(2)(scene.live(mesh, glowing("rubber"), Pga3dMotor.id))
        }
        val parts = live.map(_.node.parts(0).mesh)
        assert(parts(0).firstVertex != parts(1).firstVertex && parts.forall(_.mesh.lods == ArraySeq(MeshLod(0, 81, error = 0))))
        live(1).positions.set(3, 7, 8, 9)
        live(1).surface.setNormal(3, 0, 1, 0)
        live(1).surface.setUv(3, 0.25, 0.75)
        scene.update(live(1))
        update(scene.tables)
        for (mesh <- live) {
          val first = mesh.node.parts(0).mesh.firstVertex
          requireSame(bytesOf(geometry.positions.complete(_).slice(first, 50)), mesh.positions.memory, "positions")
          requireSame(bytesOf(geometry.surfaces.complete(_).slice(first, 50)), mesh.surface.memory, "surface")
        }
        assert(live(0).positions.x(3) != 7)

        live.foreach(_.close())
        live(0).close()
        assert(scene.roots.isEmpty && scene.tables.live.isEmpty)
        for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
        assert(taken() == before)
      }
    }
  }

  deviceTest("a vertex that is not a number is refused by its number and the mesh stays as it was; so is an update of what is removed or closed") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val sheet = scope(scene.live(TestShapes.wall(1), glowing("sheet"), at(0, 0, 5).pose))
        val viewpoint = looking(zero, 64, 64)

        def refusal(body: => Unit): String = intercept[RuntimeException](body).getMessage.nn

        val y = sheet.positions.y(2)
        sheet.positions.set(2, 0, Double.NaN, 0)
        assert(refusal(scene.update(sheet)) == "mesh 'wall': vertex 2 is not finite, (0.0, NaN, 0.0)")
        assert(drawn(scene, viewpoint).nits(32, 32).r > 0.99 * glow)
        sheet.positions.set(2, 0.5, y, 0)
        scene.update(sheet)
        scene.change(sheet.material, glowing("green", color = LinearColor(0, 1, 0)))
        val seen = drawn(scene, viewpoint).nits(32, 32)
        assert(seen.r == 0 && seen.g > 0.99 * glow)
        withScene(dark, new OneVersion(0))(other => assert(refusal(other.update(sheet)) == "wall stands in another scene"))

        scene.remove(sheet.node)
        val isGone = "wall is not in the scene any more: it is removed, or its model is closed"
        assert(refusal(scene.update(sheet)) == isGone)
        assert(drawn(scene, viewpoint).nits(32, 32).g == 0)
        sheet.close()
        assert(refusal(scene.update(sheet)) == isGone && refusal(sheet.positions.set(0, 0, 0, 0)) == "wall is closed, its vertices are written no more")
      }
    }
  }

  deviceTest("a live mesh closed after its scene is closed already") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), room = small))
      val sheet = scene.live(TestShapes.wall(1), glowing("sheet"), Pga3dMotor.id)
      scene.close()
      sheet.close()
      intercept[IllegalStateException](sheet.positions.x(0))
    }
  }
}
