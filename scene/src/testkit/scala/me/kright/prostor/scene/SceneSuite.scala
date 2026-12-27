package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.scene.cull.BlendedOrder
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Whole scenes, drawn as a program draws them. */
trait SceneSuite extends MaterialSuite {
  protected def daylight: PlainEnvironment = {
    val sun = DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
    new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
  }

  protected def withScene[T](environment: Environment, lods: LodRule[?], types: MaterialType[?]*)(body: Scene => T)(using VulkanDevice): T = {
    withScope(scope => body(scope(new Scene(glsl, environment, HdrPicture.formats(), lods, types.to(ArraySeq), small))))
  }

  protected def draw(list: VulkanCommandList, scene: Scene, viewpoint: Viewpoint, picture: HdrPicture): Unit = {
    val seen = scene.select(list, viewpoint)
    val draws = scene.prepass(list, seen, picture)
    scene.opaque(list, draws)
    scene.blended(list, draws)
    picture.resolve(list)
  }

  protected def drawn(scene: Scene, viewpoint: Viewpoint, samples: Int = 4)(using VulkanDevice): HdrTestPixels = {
    withPicture(viewpoint, samples) { picture =>
      scene.prepare(picture.colorOverDepth.targets)
      device.queue.run("test/scene")(draw(_, scene, viewpoint, picture))
      HdrTestPixels.of(picture)
    }
  }

  /** @param room pixels of the picture the mirrors borrow for one of the display */
  protected def drawnWithMirrors(scene: Scene, viewpoint: Viewpoint, samples: Int = 4, room: Int = 1)(using VulkanDevice): HdrTestPixels = withScope { scope =>
    withPicture(viewpoint, samples) { picture =>
      val borrowed = if (room == 1) picture else scope(new HdrPicture("room", picture.width * room, picture.height * room, samples = samples))
      scene.prepare(picture.colorOverDepth.targets)
      device.queue.run("test/mirrors") { list =>
        val seen = scene.select(list, viewpoint)
        scene.mirrors.draw(list, seen, borrowed)()
        val draws = scene.prepass(list, seen, picture)
        scene.opaque(list, draws)
        scene.blended(list, draws)
        picture.resolve(list)
      }
      HdrTestPixels.of(picture)
    }
  }

  /** as large as its displays */
  protected def withPicture[T](viewpoint: Viewpoint, samples: Int = 4)(body: HdrPicture => T)(using VulkanDevice): T = {
    val width = viewpoint.groups.map(group => group.x + group.width).max
    val height = viewpoint.groups.map(group => group.y + group.height).max
    withScope(scope => body(scope(new HdrPicture("test", width, height, viewpoint.groups(0).cameras.size, samples))))
  }

  /** what stands in the scene, by the draws of [[PlainDraws]], which know neither buckets nor versions nor slots
   *
   * @param lod of all meshes; what is blended goes from the farthest to the nearest */
  protected def plain(draws: PlainDraws, scene: Scene, viewpoint: Viewpoint, samples: Int = 4, lod: Int = 0)(using VulkanDevice): HdrTestPixels = {
    val things = for (root <- scene.roots; node <- TestParts.withDescendants(root); part <- node.parts; i <- 0 until node.objectCount) yield {
      draws.thing(part.mesh.mesh, part.material.value, TestParts.standing(node, i), part.emission, Math.min(lod, part.mesh.mesh.lods.size - 1))
    }
    val eye = BlendedOrder.eyeOf(viewpoint.groups(0))
    val ordered = things.sortBy(thing => -(thing.at(thing.mesh.sphere.center) - eye).norm)
    withPicture(viewpoint, samples) { picture =>
      draws.prepare(picture.colorOverDepth.targets)
      device.queue.run("test/plain")(draws.draw(_, viewpoint, picture, ordered))
      HdrTestPixels.of(picture)
    }
  }

  protected def differing(a: HdrTestPixels, b: HdrTestPixels): Seq[(x: Int, y: Int)] = {
    assert(a.width == b.width && a.height == b.height)
    a.all.filter((x, y) => a.texel(x, y, 0) != b.texel(x, y, 0) || a.texel(x, y, 1) != b.texel(x, y, 1) || a.texel(x, y, 2) != b.texel(x, y, 2))
  }

  /** bit for bit */
  protected def requireEqual(a: HdrTestPixels, b: HdrTestPixels, what: String): Unit = {
    val different = differing(a, b)
    assert(different.isEmpty, s"$what: ${different.size} pixels of ${a.width}x${a.height} differ, the first is ${different.headOption}")
  }

  /** What two programs say in other words: a compiler rounds each its own way, so a few pixels are a step of the format away. */
  protected def requireAlike(a: HdrTestPixels, b: HdrTestPixels, what: String): Unit = {
    val different = differing(a, b)
    val far = different.filter((x, y) => (0 until 3).exists(channel => Math.abs(a.texel(x, y, channel) - b.texel(x, y, channel)) > 0.005 * b.texel(x, y, channel)))
    assert(far.isEmpty && different.size <= 1e-3 * a.width * a.height, s"$what: ${different.size} pixels of ${a.width}x${a.height} differ, far from equal are ${far.take(5)}")
  }

  /** at `eye`, along z */
  protected def looking(eye: Pga3dPoint, width: Int, height: Int, fovY: Double = 0.8): Viewpoint = {
    val camera = Camera(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, fovY, width.toDouble / height)
    Viewpoint(eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width, height)))
  }
}
