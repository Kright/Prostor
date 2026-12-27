package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.scene.TestMirrors
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.util.Using

/** Lamps, their points, their shadows and those of the sun as a mirror shows them, against the same drawn from behind the glass. */
class MirrorLightSuite extends GlslDeviceSuite {
  /** @return error of the mirror, and of a mirror that shows the sky alone */
  private def compared(environment: Environment, hasSun: Boolean, name: String)(using VulkanDevice): (mirror: Double, sky: Double) = withScope { scope =>
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val road = new MirroredRoad(scope, glsl, environment, hasSun)
      val sky = road.drawn(s"$name-without", hasPictures = false)()
      val seen = road.drawn(s"$name-mirror")()
      val truth = road.truth(s"$name-truth")
      (mirror = TestMirrors.meanError(seen, truth), sky = TestMirrors.meanError(sky, truth))
    }
  }

  deviceTest("by night a mirror shows what lamps light, near ones and those out of the near cube, their lenses, their points far away, a pane before them and the shadows of balls") {
    val error = compared(TestNight.clear, hasSun = false, "lamps")
    info(s"$error")
    assert(error.mirror < 0.03 && error.sky > 0.5)
  }

  deviceTest("by day it shows the shadows of the sun") {
    val sun = DirectionalLight(Pga3dVector(0.5, 0.6, 0.3).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
    val error = compared(new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun), hasSun = true, "sun")
    info(s"$error")
    assert(error.mirror < 0.03 && error.sky > 0.2)
  }
}
