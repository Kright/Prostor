package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanRays}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The flank of a car that its driver sees in a mirror, at a grazing angle: a paint that mirrors the world by rays. */
class MirroredPaintSuite extends SceneSuite, VulkanRays {
  private val zero = Pga3dPoint(0, 0, 0)
  private val red = LinearColor(0.4, 0.02, 0.02)
  private val lacquer: MaterialType[NoParameters] = MaterialType("lacquer",
    s"Surface surface(SurfacePoint at, MaterialRow row, NoParameters own) { Surface s = standardSurface(at, row); s.color = vec3(${red.r}, ${red.g}, ${red.b}); return s; }",
    isTraced = true)((_, _) => NoParameters())

  private val paint = Material("paint", baseColor = red, roughness = 0.1)
  private val standard = RayMaterial(paint)
  private val ownWithRow = paint.copy(slot = MaterialSlot("lacquer", Map.empty, Map.empty))
  private val ownWithoutRow = ownWithRow.copy(baseColor = LinearColor.white)

  private val even = 1000.0
  private val standsAt = Placement.at(0, 0, 1)
  private val viewpoint = looking(zero, 300, 300)

  /** its structures are there */
  private def withFlank[T](environment: Environment, material: Material, radius: Double = MirrorMaterial.flat)(body: (Scene, SceneRays, SceneNode) => T)(using VulkanDevice): T = withScope { scope =>
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new OneVersion(0), ArraySeq(lacquer), small, reflections = RayReflections))
    val rays = scope(new SceneRays(glsl, scene))
    scene.mirrors.scale = 1
    scene.add(scene.load(Model(TestShapes.sphere(rings = 48), material)), Placement.at(-2.6, 0, -1.5, scale = 2.3))
    val glass = scene.add(scene.load(Model(TestShapes.wall(1), MirrorMaterial(Material("silver", baseColor = LinearColor.white), radius = radius))), standsAt)
    settle(scene, rays)
    body(scene, rays, glass)
  }

  private def settle(scene: Scene, rays: SceneRays)(using VulkanDevice): Unit = {
    for (_ <- 0 until 12) shown(scene, rays, viewpoint, MirrorsByCamera, perPixel = 1)
    assert(rays.pending == 0)
  }

  private def shown(scene: Scene, rays: SceneRays, from: Viewpoint, choice: MirrorChoice, perPixel: Int)(using VulkanDevice): HdrTestPixels = withPicture(from) { picture =>
    scene.mirrors.choice = choice
    rays.settings = RaySettings(perPixel = perPixel)
    scene.prepare(picture.colorOverDepth.targets)
    device.queue.run("test/paint") { list =>
      val seen = scene.select(list, from)
      rays.follow(list, seen)
      scene.mirrors.draw(list, seen, picture)()
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      picture.resolve(list)
    }
    HdrTestPixels.of(picture)
  }

  /** by the eye behind the glass, which is not there; left and right are exchanged */
  private def direct(scene: Scene, rays: SceneRays, glass: SceneNode, perPixel: Int)(using VulkanDevice): HdrTestPixels = {
    scene.show(glass, isShown = false)
    val truth = shown(scene, rays, TestMirrors.reflected(viewpoint, MirrorShape.of(TestShapes.wall(1)).at(standsAt)), MirrorsByCamera, perPixel)
    scene.show(glass, isShown = true)
    truth
  }

  private val ways = Seq(("camera", MirrorsByCamera), ("rays", MirrorsByRays))

  for ((name, material) <- Seq("the standard one" -> standard, "of a type of its own" -> ownWithRow)) {
    deviceTest(s"under an even sky no paint is brighter than the sky, seen directly, in a flat mirror and in a bulging one: $name") {
      val sky = Radiance(even, even, even)
      for (radius <- Seq(MirrorMaterial.flat, 1.2)) {
        withFlank(new PlainEnvironment(sky, sky, DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))), material, radius) { (scene, rays, glass) =>
          for (perPixel <- 0 to 2) {
            val pictures = ("directly", direct(scene, rays, glass, perPixel)) +: ways.map((way, choice) => (way, shown(scene, rays, viewpoint, choice, perPixel)))
            for ((way, seen) <- pictures) {
              val shares = seen.all.map((x, y) => seen.nits(x, y).r / even)
              assert(shares.max < 1.01 && shares.min < 0.5, s"$way, radius $radius, $perPixel rays: ${shares.min} to ${shares.max}")
            }
          }
        }
      }
    }

    deviceTest(s"by day over a road a paint in a mirror is what an eye behind the glass sees: $name") {
      withFlank(daylight, material) { (scene, rays, glass) =>
        scene.add(scene.load(Model(SolidMesh.box("road", -50, -1.2, -50, 50, -1, 50), Material("road", baseColor = LinearColor(0.5, 0.45, 0.4), roughness = 0.9))), Placement.id)
        settle(scene, rays)
        for (perPixel <- 0 to 2) {
          val truth = direct(scene, rays, glass, perPixel)
          for ((way, choice) <- ways) {
            val error = TestMirrors.meanError(shown(scene, rays, viewpoint, choice, perPixel).save(s"flank-$way-$perPixel"), truth)
            info(f"$way, $perPixel rays: $error%.4f")
            assert(error < 0.01)
          }
        }
      }
    }
  }

  deviceTest("a ray sees a type of one's own by its row: a red that only `surface` knows is red in a mirror by a camera and white by rays") {
    withFlank(daylight, ownWithoutRow) { (scene, rays, _) =>
      def redness(choice: MirrorChoice, name: String): Double = {
        val nits = shown(scene, rays, viewpoint, choice, perPixel = 2).save(s"flank-white-row-$name").nits(290, 150)
        nits.r / nits.b
      }
      val (byCamera, byRays) = (redness(MirrorsByCamera, "camera"), redness(MirrorsByRays, "rays"))
      info(f"red over blue: $byCamera%.2f by a camera, $byRays%.2f by rays")
      assert(byCamera > 3 && byRays < 1)
    }
  }

  deviceTest("a material whose colour is only in the maps of its slot is told of where there are rays, and one that says its colour is not") {
    withScope { scope =>
      val picture = TestParts.texture(TestParts.image(new Random(1), "red", 4, 4))
      val hidden = Material("body", slot = MaterialSlot("lacquer", Map.empty, Map("diffuse" -> SlotMap(picture, MapRole.Color))))
      def notes(material: Material, reflections: SceneReflections): Seq[String] = {
        val scene = scope(new Scene(glsl, daylight, null, new OneVersion(0), ArraySeq(lacquer), small, reflections = reflections))
        scene.load(Model(TestShapes.wall(1), material)).notes
      }

      assert(notes(hidden, RayReflections) == Seq("rays see material 'body' without its colour, which only the maps of its slot have: `raytracing/README.md`, What to know"))
      assert(notes(hidden, SkyReflections).isEmpty)
      val honest = Seq(hidden.copy(baseColor = red), hidden.copy(baseColorMap = picture), hidden.copy(transmission = 1),
        hidden.copy(slot = MaterialSlot("lacquer", Map.empty, Map("mask" -> SlotMap(picture, MapRole.Data)))), RayMaterial(Material("plain")))
      for (material <- honest) assert(notes(material, RayReflections).isEmpty, material)
    }
  }
}
