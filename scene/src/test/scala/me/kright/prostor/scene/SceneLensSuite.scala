package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrPicture, HdrTestPixels, Radiance}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Using

class SceneLensSuite extends SceneSuite {
  private val viewpoint = looking(Pga3dPoint(0, 0, 0), 320, 80)
  private val white = Material("lens", baseColor = LinearColor.black, emission = LinearColor.white)

  private val lighting = new TestLighting("vec3(0.0)")

  private def withLamps(types: MaterialType[?]*)(body: Scene => Unit)(using VulkanDevice): Unit = withScope { scope =>
    body(scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), types.to(ArraySeq), small, lighting)))
  }

  private def seen(scene: Scene)(using device: VulkanDevice): HdrTestPixels = withPicture(viewpoint) { picture =>
    device.queue.run("test/lens") { list =>
      val light = new TestFrameLight(lighting, list.write(TestLight(1, 1, 100)))
      val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
      scene.opaque(list, draws, light)
      scene.blended(list, draws, light)
      picture.resolve(list)
    }
    HdrTestPixels.of(picture)
  }

  /** of a thing six metres away */
  private def nitsAt(pixels: HdrTestPixels, x: Double): Radiance = pixels.nits((160 - pixelsOfMetre(80, 6, fovY = 0.8) * x).toInt, 40)

  private def requireNits(found: Radiance, expected: Radiance, what: String): Unit = {
    for ((a, b) <- Seq(found.r -> expected.r, found.g -> expected.g, found.b -> expected.b)) assert(Math.abs(a - b) <= 0.02 * b, s"$what: $found, $expected")
  }

  private def ofLamp(number: Int, factor: Double = 1): Radiance = Radiance(100 * (number + 1) * factor, 50 * (number + 1) * factor, 25 * (number + 1) * factor)

  private def ball(material: Material): Model = Model(TestShapes.sphere(rings = 24), material)

  deviceTest("each place of a lens glows by a lamp of its own, whatever its material emits; what is no lens glows as it did") {
    withLamps(TestTypes.waving) { scene =>
      val materials = ArraySeq(white, Material("orange", baseColor = LinearColor.black, emission = LinearColor(700, 300, 0.01)),
        Material("glass", MaterialState.Blended, baseColor = LinearColor.black, emission = LinearColor(3, 2, 1)))
      for (material <- materials) {
        val node = scene.add(scene.load(ball(material)), FlatArray.from(ArraySeq(ahead(6, x = -3), ahead(6, x = 0))))
        val other = scene.add(scene.load(ball(material)), ahead(6, x = 3))
        val before = seen(scene)
        scene.lens(node, lamp = 5)
        val pixels = seen(scene)
        for (i <- 0 until 2) requireNits(nitsAt(pixels, 3 * i - 3), ofLamp(5 + i), s"${material.name} $i")
        requireNits(nitsAt(pixels, 3), nitsAt(before, 3), material.name)
        scene.emit(node, 0.25)
        requireNits(nitsAt(seen(scene), 0), ofLamp(6, factor = 0.25), s"${material.name}, dimmed")
        scene.emit(node, 1)
        scene.lens(node, lamp = null)
        requireEqual(seen(scene), before, s"${material.name}, no lens any more")
        scene.remove(node)
        scene.remove(other)
      }
    }
  }

  deviceTest("a texture of the emission stays on the lens") {
    withLamps() { scene =>
      val node = scene.add(scene.load(ball(white.copy(emissionMap = TestShapes.plain("half", 128, 128, 128)))), ahead(6))
      scene.lens(node, lamp = 0)
      requireNits(nitsAt(seen(scene), 0), ofLamp(0, factor = 128 / 255.0), "a grey map")
    }
  }

  deviceTest("a lens is of the node itself and of one material if it is said, its size is that of what glows") {
    withLamps() { scene =>
      val housing = Material("housing", baseColor = LinearColor.black)
      val red = white.copy(name = "red", emission = LinearColor(1, 0, 0))
      val part = new Node("lamp", Placement.id, ArraySeq(MeshPart(TestShapes.wall(2), white), MeshPart(TestShapes.wall(1), red), MeshPart(TestShapes.wall(8), housing)), ArraySeq.empty)
      val loaded = scene.load(new Model(part, ArraySeq.empty))
      val node = scene.add(loaded, ahead(6))
      val below = scene.add(loaded, ahead(1), under = node)
      assert(scene.lens(node, lamp = 0) == SeenArea(0, 0, 5) && scene.lens(node, lamp = 0, loaded.material("red")) == SeenArea(0, 0, 1))
      assert(node.parts.map(_.lens) == Seq(0, 0, -1) && below.parts.forall(_.lens < 0))
    }
  }

  deviceTest("a lens casts no shadow, and does again when it is none") {
    withLamps() { scene =>
      val node = scene.add(scene.load(ball(white)), ahead(6))
      Using.resource(scene.trackCasters()) { track =>
        def told(): (Int, Boolean) = {
          device.queue.run("test/track") { list =>
            scene.select(list, viewpoint)
            track.take(list)
          }
          val kinds = ObjectBounds.seenIn.of(records(scene.tables.objects.bounds, node.parts.head.firstSlot, 1).head.chain)
          (track.still.size, (kinds & ViewKind.Shadow.bit) != 0)
        }

        assert(told() == (0, true) && told() == (0, true))
        scene.lens(node, lamp = 0)
        assert(told() == (1, false) && told() == (0, false))
        scene.lens(node, lamp = 1)
        assert(told() == (0, false))
        scene.show(node, isShown = false)
        scene.show(node)
        assert(told() == (0, false))
        scene.lens(node, lamp = null)
        assert(told() == (1, true))
      }
    }
  }

  deviceTest("what cannot be a lens is refused by name") {
    def refused(body: => Unit): String = intercept[IllegalArgumentException](body).getMessage.nn

    withLamps() { scene =>
      val model = scene.load(ball(Material("stone")))
      val stone = scene.add(model, ahead(6))
      assert(refused(scene.lens(stone, 0)) == s"$stone is to be a lens, but nothing of it emits")
      assert(refused(scene.lens(stone, 0, model.material("stone"))) == s"$stone is to be a lens, but no ${model.material("stone")} of it emits")
      assert(refused(scene.lens(stone, -1)) == s"$stone is to be the lens of the lamp -1, they count from 0")
      val repeated = new Node("row", Placement.id, ArraySeq(MeshPart(TestShapes.wall(1), white)), ArraySeq.empty, copies = FlatArray.from(ArraySeq(ahead(0), ahead(0, x = 2))))
      val row = scene.add(scene.load(new Model(repeated, ArraySeq.empty)), ahead(6))
      assert(refused(scene.lens(row, 0)) == s"$row is to be the lens of one lamp, but its parts are repeated at 2 places")
    }
    withScene(dark, new OneVersion(0)) { scene =>
      val node = scene.add(scene.load(ball(white)), ahead(6))
      assert(refused(scene.lens(node, 0)) == s"$node is to be the lens of a lamp, but the scene was made without a `lighting`")
    }
  }
}
