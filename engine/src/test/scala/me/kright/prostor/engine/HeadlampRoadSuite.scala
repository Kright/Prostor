package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.*
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.{VulkanFormat, VulkanPhysicalDevice, VulkanValidation}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The luminance of a dry road over the lux across the beam, mcd/m² a lux, by one's own headlamps: the lamp at 0.57 m, the eye at 1.1 m and 1.6 m behind it.
 * Measured: Schnell, Zwahlen, Smith, "Reflective properties of selected road surfaces for an automobile headlamp geometry", table 1, between its angles. */
class HeadlampRoadSuite extends ProstorAppTests {
  private val metres = ArraySeq(10.0, 15.0, 20.0, 25.0)

  private def ofRoad(color: Double, diffuseRoughness: Double, card: VulkanPhysicalDevice): ArraySeq[Double] = {
    val night = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
    Using.resource(new ProstorApp("test", 160, 100, new HeadlessRun(Int.MaxValue, loadsAtOnce = true), environment = night, validation = VulkanValidation.Core, card = sameAs(card),
      executor = _.run(), cache = null, startWith = _ => AppSettings(color = VulkanFormat.Rgba16Float))) { app =>
      import app.given
      val asphalt = Material("asphalt", baseColor = LinearColor(color, color, color), roughness = 0.9, diffuseRoughness = diffuseRoughness)
      app.build("road")(Model(SolidMesh.box("road", Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 150))), asphalt))
      val candela = 10_000.0
      app.lights.add(Lamp(Beam.point(candela), LampColor.white, reach = 1e5), Placement.at(0, 0.57, 0))
      app.exposure = 1
      metres.map { metres =>
        val camera = new FlyingCamera(Pga3dPoint(0, 1.1, -1.6))
        camera.lookAt(Pga3dPoint(0, 0, metres))
        for (_ <- 0 until 4) {
          assert(app.nextFrame())
          app.draw(app.look(camera.pose, fovY = 0.002))
        }
        val lux = candela / (metres * metres + 0.57 * 0.57)
        HdrTestPixels.of(app.picture).nits(80, 50).g / lux * 1000
      }
    }
  }

  cardTest("a dry road by headlamps from 10 to 25 m is as bright as measured asphalt to a tenth, one of 7 months and one of 8 years") { card =>
    val measured = ArraySeq((0.08, 0.9, ArraySeq(11.93, 11.24, 10.98, 10.73)), (0.14, 1.0, ArraySeq(19.96, 19.50, 19.63, 19.60)))
    for ((color, diffuseRoughness, expected) <- measured) {
      val found = ofRoad(color, diffuseRoughness, card)
      info(s"$color, $diffuseRoughness: ${found.map(rl => f"$rl%.2f").mkString(", ")}")
      for ((rl, asphalt) <- found.zip(expected)) assert(Math.abs(rl / asphalt - 1) < 0.1, s"$found")
    }
    assert(ofRoad(0.08, 0, card).forall(_ < 3.5))
  }
}
