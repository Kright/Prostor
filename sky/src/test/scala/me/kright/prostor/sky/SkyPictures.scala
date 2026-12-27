package me.kright.prostor.sky

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.tone.{EyeAdaptation, EyeTone, Glare, Meter, PlainTone, Tone}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.sky.TestSky.towards
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.Pad

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** Pictures to look at: `PlainTone` with the exposure chosen by hand, `PlainTone` and `EyeTone` with that of a `Meter` and an `EyeAdaptation`:
 * `sky/Test/runMain me.kright.prostor.sky.SkyPictures folder`. */
object SkyPictures {
  private val moonUp = towards(200, 35)

  /** degrees and metres; ev100 as a photographer has it */
  private type Shot = (name: String, sun: Pga3dVector, moon: Pga3dVector | Null, planet: Planet, height: Double, look: Double, down: Double,
    fov: Double, ev100: Double)

  private val shots = ArraySeq[Shot](
    (name = "noon", sun = towards(180, 60), moon = null, planet = Planet.earth, height = 1.7, look = 150, down = -8, fov = 60, ev100 = 14.7),
    (name = "noon_sun", sun = towards(180, 45), moon = null, planet = Planet.earth, height = 1.7, look = 180, down = -30, fov = 70, ev100 = 15),
    (name = "evening", sun = towards(260, 8), moon = null, planet = Planet.earth, height = 1.7, look = 235, down = -8, fov = 60, ev100 = 13.5),
    (name = "sunset", sun = towards(260, 0.6), moon = null, planet = Planet.earth, height = 1.7, look = 250, down = -8, fov = 60, ev100 = 11),
    (name = "sunset_back", sun = towards(260, 0.6), moon = null, planet = Planet.earth, height = 1.7, look = 80, down = -8, fov = 60, ev100 = 9),
    (name = "dusk", sun = towards(260, -4), moon = null, planet = Planet.earth, height = 1.7, look = 250, down = -8, fov = 60, ev100 = 6),
    (name = "night_moon", sun = towards(20, -35), moon = moonUp, planet = Planet.earth, height = 1.7, look = 190, down = -22, fov = 60, ev100 = -3.5),
    (name = "crescent", sun = towards(260, -8), moon = towards(255, 6), planet = Planet.earth, height = 1.7, look = 255, down = -5, fov = 4, ev100 = 4),
    (name = "from_10km", sun = towards(180, 40), moon = null, planet = Planet.earth, height = 10_000, look = 150, down = 12, fov = 60, ev100 = 14.7),
    (name = "from_10km_low", sun = towards(180, 4), moon = null, planet = Planet.earth, height = 10_000, look = 170, down = 4, fov = 60, ev100 = 13),
    (name = "haze_5km", sun = towards(180, 35), moon = null, planet = Planet.earth.hazy(5000), height = 1.7, look = 150, down = -8, fov = 60, ev100 = 14.7),
    (name = "fog_100m", sun = towards(180, 35), moon = null, planet = Planet.earth.foggy(100, 50), height = 1.7, look = 150, down = -8, fov = 60, ev100 = 14))

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("sky pictures", VulkanValidation.Core))
    given device: VulkanDevice = scope(new VulkanDevice(instance))
    val glsl = scope(new ShadercCompiler)
    val sky = scope(new SkyEnvironment(glsl))
    val spheres = scope(new TestSpheres(glsl, sky))
    val plain = scope(new PlainTone(glsl))
    val glare = scope(new Glare(glsl))
    val meter = scope(new Meter(glsl, glare, inFlight = 1))
    val seen = scope(new EyeTone(glsl, glare))
    val picture = scope(new HdrPicture("pictures", 960, 600))
    val shown = scope(new VulkanImage(VulkanImageInfo("pictures/shown", VulkanFormat.Rgba8, 960, 600, target = true)))
    for (shot <- shots) {
      sky.planet = shot.planet
      sky.sun = shot.sun
      sky.moon = shot.moon
      val forward = towards(shot.look, -shot.down)
      val eye = Pga3dPoint(0, shot.height, 0)
      val camera = Camera(eye, forward, up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(Math.toRadians(shot.fov), 1.6))
      picture.exposure = Exposure.ofEv100(shot.ev100)
      val viewpoint = Viewpoint(camera, picture)
      def draw(suffix: String, tone: Tone): Unit = {
        device.queue.run(shot.name) { list =>
          spheres.draw(list, viewpoint, picture, spheresFor(camera, viewpoint.origin))
          glare.draw(list, viewpoint, picture)
          meter.measure(list, viewpoint, picture)
          tone.draw(list, picture, shown)
        }.await()
        VulkanPng.save(shown.whole, Path.of(args(0), s"${shot.name}$suffix.png").nn)
      }

      draw("", plain)
      val adaptation = new EyeAdaptation
      for (_ <- 0 until 20) {
        device.queue.run(shot.name) { list =>
          spheres.draw(list, viewpoint, picture, spheresFor(camera, viewpoint.origin))
          glare.draw(list, viewpoint, picture)
          meter.measure(list, viewpoint, picture)
        }.await()
        picture.exposure = adaptation.follow(meter.poll(), seconds = 2)
      }
      draw("-metered", plain)
      draw("-eye", seen)
      println(f"${shot.name}: adapted to ${meter.poll()}%.4g cd/m2, EV100 ${Exposure.ev100(picture.exposure)}%.1f")
    }
  }

  /** smooth to rough, gold above and paint below, 6 m away; behind them hills of 300 m at 2, 7, 20 and 50 km */
  private def spheresFor(camera: Camera, origin: Pga3dPoint): ArraySeq[TestSphere] = {
    val near = for (metallic <- ArraySeq(1f, 0f); i <- 0 until 5) yield {
      val towards = camera.towards(0.14 + 0.18 * i, if (metallic == 1f) 0.68 else 0.88)
      val color = if (metallic == 1f) Radiance(1.0, 0.78, 0.34) else Radiance(0.5, 0.5, 0.5)
      TestSphere((camera.eye - origin) + towards * 6, radius = (0.43 * camera.window.top / 0.577).toFloat, color, metallic, roughness = 0.25f * i, Pad())
    }
    val far = for (((metres, i)) <- ArraySeq(2000.0, 7000.0, 20_000.0, 50_000.0).zipWithIndex) yield {
      val towards = camera.towards(0.2 + 0.2 * i, 0.4)
      val level = Pga3dVector(towards.x, 0, towards.z).normalizedByNorm
      TestSphere((camera.eye - origin) + level * metres + Pga3dVector(0, -camera.eye.y, 0), radius = 300f, Radiance(0.1, 0.13, 0.05), metallic = 0f, roughness = 1f, Pad())
    }
    if (camera.window.top > 0.1) near ++ far else near
  }
}
