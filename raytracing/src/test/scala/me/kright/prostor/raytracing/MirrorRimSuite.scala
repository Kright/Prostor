package me.kright.prostor.raytracing

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.scene.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanRays}

import scala.collection.immutable.ArraySeq

/** What stands close before a glass, and how it is bent, by a camera and by rays. */
class MirrorRimSuite extends SceneSuite, VulkanRays {
  private val choices = ArraySeq("camera" -> MirrorsByCamera, "rays" -> MirrorsByRays)
  private val radii = ArraySeq("flat" -> MirrorMaterial.flat, "a ball" -> 1.2)

  private def withMirror[T](body: (DoorMirror, MirrorChoice => HdrTestPixels) => T)(using VulkanDevice): T = withScope { scope =>
    val environment = new PlainEnvironment(Radiance(1500, 2500, 4500), Radiance(1200, 1000, 800), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small, reflections = RayReflections))
    val rays = scope(new SceneRays(glsl, scene))
    val mirror = new DoorMirror(scene)
    for (_ <- 0 until 14) drawn(scene, rays, mirror.viewpoint, MirrorsByCamera, perPixel = 1)
    assert(rays.pending == 0)
    body(mirror, drawn(scene, rays, mirror.viewpoint, _, perPixel = 16))
  }

  private def drawn(scene: Scene, rays: SceneRays, viewpoint: Viewpoint, choice: MirrorChoice, perPixel: Int)(using VulkanDevice): HdrTestPixels = withPicture(viewpoint) { picture =>
    scene.mirrors.choice = choice
    rays.settings = RaySettings(perPixel = perPixel)
    scene.prepare(picture.colorOverDepth.targets)
    device.queue.run("test/rim") { list =>
      val seen = scene.select(list, viewpoint)
      rays.follow(list, seen)
      scene.mirrors.draw(list, seen, picture)()
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      picture.resolve(list)
    }
    HdrTestPixels.of(picture)
  }

  /** the share of pixels that differ by more than 12 of 255 */
  private def apart(a: HdrTestPixels, b: HdrTestPixels): Double = {
    def shown(pixels: HdrTestPixels, x: Int, y: Int, channel: Int): Double = 255 * SrgbCurve.fromLinear(Math.clamp(pixels.texel(x, y, channel) / HdrPicture.white, 0.0, 1.0))
    a.all.count((x, y) => (0 until 3).exists(channel => Math.abs(shown(a, x, y, channel) - shown(b, x, y, channel)) > 12)).toDouble / (a.width * a.height)
  }

  deviceTest("a glass turned by nothing shows neither the rim nor the bowl nor a gap at their foot if the clearance is more than the rim is high, from the frame on that is told so") {
    withMirror { (mirror, seen) =>
      for ((bend, radius) <- radii; (way, choice) <- choices) {
        mirror.bend(radius)
        mirror.reflectBowl(false)
        mirror.clear(0.03)
        val without = seen(choice)
        mirror.reflectBowl(true)
        val shares = for (clearance <- ArraySeq(MirrorAim.least, 0.03, 0.01, 0.02)) yield {
          mirror.clear(clearance)
          apart(seen(choice).save(s"rim-$bend-$way-$clearance"), without)
        }
        info(shares.map(share => f"$share%.4f").mkString(s"$bend by $way, with 0.1, 3, 1, 2 cm: ", ", ", ""))
        assert(shares(0) > 0.02 && shares(1) == 0 && shares(2) > 0.01 && shares(3) < 1e-3)
      }
    }
  }

  deviceTest("without a rim a turn by nothing leaves the picture of a camera as it is") {
    withMirror { (mirror, seen) =>
      mirror.reflectBowl(false)
      for ((bend, radius) <- ("as its mesh" -> Double.NaN) +: radii) {
        mirror.bend(radius)
        mirror.clear(null)
        val without = seen(MirrorsByCamera)
        mirror.clear(MirrorAim.least)
        requireEqual(seen(MirrorsByCamera), without, bend)
      }
    }
  }

  deviceTest("a radius that is not of the mesh is seen by rays as by a camera, aimed or not") {
    withMirror { (mirror, seen) =>
      mirror.reflectBowl(false)
      for (clearance <- ArraySeq[Double | Null](null, 0.03)) {
        mirror.clear(clearance)
        mirror.bend(MirrorMaterial.flat)
        val flat = seen(MirrorsByRays)
        mirror.bend(1.2)
        val (byRays, byCamera) = (seen(MirrorsByRays), seen(MirrorsByCamera))
        info(f"flat ${apart(flat, byRays)}%.4f, a camera ${apart(byCamera, byRays)}%.4f")
        assert(apart(flat, byRays) > 0.1 && apart(byCamera, byRays) < 0.005)
      }
    }
  }
}
