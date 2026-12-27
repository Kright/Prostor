package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.Pad

import java.time.Instant
import scala.collection.immutable.ArraySeq

/** The example of `sky/README.md`. */
class SkyReadmeSuite extends VulkanGlslSuite {
  deviceTest("spheres in the sky of Greenwich on a summer evening") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl, Planet.earth.hazy(visibility = 40_000)))
      val spheres = scope(new TestSpheres(glsl, sky))
      val greenwich = Almanac(latitude = 0.8985, longitude = 0.0)
      val moment = Instant.parse("2026-06-21T17:00:00Z")

      val picture = scope(new HdrPicture("main", width = 320, height = 200))
      val pose = Pga3dTranslator.addVector(Pga3dVector(0, 1.7, 0)).toMotor
      val viewpoint = Viewpoint(Camera(pose, fovY = 1.0, aspect = 1.6), picture)
      val all = ArraySeq(TestSphere(Pga3dVector(0, 0, 5), radius = 1f, Radiance(0.8, 0.8, 0.8), metallic = 0f, roughness = 0.5f, Pad()))
      val frames = scope(new VulkanFrames())

      sky.heavens = greenwich.at(moment)
      frames.await()
      frames.frame { list =>
        spheres.draw(list, viewpoint, picture, all)
      }

      val seen = HdrTestPixels.of(picture)
      assert(seen.nits(160, 5).b > 1000 && seen.nits(160, 5).b > seen.nits(160, 5).r)
      assert(seen.nits(160, 100).g > 500)
    }
  }

  deviceTest("spheres under clouds") {
    withScope { scope =>
      val picture = scope(new HdrPicture("main", width = 320, height = 200))
      val viewpoint = Viewpoint(Camera(Pga3dTranslator.addVector(Pga3dVector(0, 1.7, 0)).toMotor, fovY = 1.0, aspect = 1.6), picture)
      val all = ArraySeq(TestSphere(Pga3dVector(0, 0, 5), radius = 1f, Radiance(0.8, 0.8, 0.8), metallic = 0f, roughness = 0.5f, Pad()))
      val frames = scope(new VulkanFrames())
      val dt = 1.0 / 120

      val sky = scope(new SkyEnvironment(glsl))
      val cloudy = scope(new CloudySky(sky, glsl))
      val spheres = scope(new TestSpheres(glsl, cloudy))
      sky.heavens = Almanac(latitude = 0.8985, longitude = 0.0).at(Instant.parse("2026-06-21T12:00:00Z"))
      cloudy.clouds = Clouds(cover = 0.4, base = 1300, wind = Pga3dVector(9, 0, 4))
      cloudy.advance(dt)
      frames.await()
      frames.frame { list =>
        spheres.draw(list, viewpoint, picture, all)
      }

      val seen = HdrTestPixels.of(picture)
      val top = (0 until 320).map(x => seen.nits(x, 5))
      assert(top.exists(nits => nits.b < 1.1 * nits.r) && top.exists(nits => nits.b > 1.5 * nits.r), "clouds and the blue between them")
    }
  }

  displaysTest("three monitors of a cockpit show one sky: at a seam nothing changes more than from pixel to pixel") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      val spheres = scope(new TestSpheres(glsl, sky))
      val width = 128
      val picture = scope(new HdrPicture("cockpit", 3 * width, height = 72, samples = 1))
      val car = Pga3dTranslator.addVector(Pga3dVector(0, 800, 0)).toMotor
      val hidden = TestSphere(Pga3dVector(0, -1e5, 0), radius = 1f, Radiance(0, 0, 0), metallic = 0f, roughness = 1f, Pad())
      for ((elevation, ev100) <- ArraySeq((25.0, 14.0), (0.5, 10.0), (-5.0, 5.0))) {
        picture.exposure = Exposure.ofEv100(ev100)
        sky.heavens = Heavens(sun = TestSky.towards(195, elevation))
        device.queue.run("cockpit")(spheres.draw(_, TestCameras.cockpit(car, width, 72), picture, ArraySeq(hidden)))
        val seen = HdrTestPixels.of(picture)
        for (y <- 0 until 72; seam <- ArraySeq(width, 2 * width)) {
          def step(x: Int): Double = Math.abs(seen.nits(x, y).g / seen.nits(x - 1, y).g - 1)

          assert(step(seam) < 2 * Math.max(step(seam - 1), step(seam + 1)) + 0.02, s"$elevation: $seam, $y")
        }
      }
    }
  }
}
