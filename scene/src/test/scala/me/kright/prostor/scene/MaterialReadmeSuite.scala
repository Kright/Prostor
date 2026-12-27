package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import scala.collection.immutable.ArraySeq

final case class Wet(level: Float, puddles: GpuTexture) derives GpuStruct

class MaterialReadmeSuite extends MaterialSuite, ReadmeListings {
  val wetRoad = MaterialType("wet_road", """
    Surface surface(SurfacePoint at, MaterialRow row, Wet own) {
      Surface s = standardSurface(at, row);
      s.roughness = mix(s.roughness, 0.05, own.level * sampled(own.puddles, at.uv).r);
      return s;
    }""") { (slot, maps) => Wet(slot.numbers("wetness").toFloat, maps("puddles")) }

  test("the example of a material of one's own is that of the README") {
    requireListed("\"wet_road\"")
  }

  deviceTest("a wet road is as smooth as the number and the map of its slot make it") {
    val environment = new PlainEnvironment(Radiance(9000, 9000, 9000), black, DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
    val reference = new ReferenceLight(environment)
    withDraws(environment, wetRoad) { draws =>
      withScope { scope =>
        val slot = MaterialSlot("wet_road", Map("wetness" -> 0.75), Map("puddles" -> SlotMap(TestShapes.plain("puddles", 128, 0, 0), MapRole.Data)))

        val asphalt = Material("asphalt", baseColor = LinearColor(0.05, 0.05, 0.05), roughness = 0.9)
        val sphere = TestShapes.sphere()
        val camera = cameraOf(400, 200)
        val seen = drawn(draws, camera, 400, 200, samples = 1,
          draws.thing(sphere, asphalt, ahead(10, x = 1.5)), draws.thing(sphere, asphalt.copy(slot = slot), ahead(10, x = -1.5)))
        for ((x, roughness) <- ArraySeq(1.5 -> 0.9, -1.5 -> (0.9 + (0.05 - 0.9) * 0.75 * 128 / 255))) {
          val spot = TestCameras.pictured(camera, ahead(10, x).pose.origin)
          val toEye = -ahead(10, x).pose.origin.toVectorUnsafe.normalizedByNorm
          val expected = reference.seen(SeenSurface(toEye, LinearColor(0.05, 0.05, 0.05), roughness = roughness), toEye, turned = 0)
          assert(Math.abs(seen.nits((spot.x * 400).toInt, 100).r / expected.r - 1) < 0.03, s"at $x")
        }
      }
    }
  }
}
