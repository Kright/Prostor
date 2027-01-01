package me.kright.prostor.scenery

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.model.*
import me.kright.prostor.sky.{EarthSky, Heavens, Planet}
import me.kright.prostor.view.Radiance
import me.kright.prostor.vulkan.VulkanValidation

import scala.collection.immutable.ArraySeq
import scala.util.Using

class SceneryGlowSuite extends ExampleTests {
  cardTest("by night a large town lights the sky warm, and most of all low over the horizon") { card =>
    val sky = new SceneryGlow(new EarthSky(Heavens.over(Math.toRadians(40), dayOfYear = 172, solarHour = 0), Planet.earth.hazy(50_000)))
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(100), environment = sky, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      app.exposure = 6
      app.build("a box far below")(Model(Node("box", Placement.at(0, -500, 0), parts = ArraySeq(MeshPart(SolidMesh.box("box", -1, 0, -1, 1, 1, 1), Material("box"))))))
      val eye = Placement.looking(Pga3dPoint(0, 300, 0), Pga3dPoint(0, 500, -1000))

      /** of the sky at the bottom of the picture and at its top */
      def shown(nits: Radiance): (low: Seq[Int], high: Seq[Int]) = {
        sky.nits = nits
        for (_ <- 0 until 2) {
          assert(app.nextFrame())
          app.draw(app.look(eye.pose))
        }
        val pixels = shownBy(app)
        (pixels.rgba(80, 55), pixels.rgba(80, 2))
      }

      val dark = shown(Radiance(0, 0, 0))
      val lit = shown(SceneryGlow.of(homes = 400, night = 1))
      val told = s"${dark.low} to ${lit.low}, above ${dark.high} to ${lit.high}"
      assert(lit.low(0) > dark.low(0) + 10, told)
      assert(lit.low(0) > lit.low(2) + 5, told)
      assert(lit.low(0) - dark.low(0) > lit.high(0) - dark.high(0), told)
    }
  }

  test("by day a city lights nothing") {
    assert(SceneryGlow.of(homes = 1000, night = 0) == Radiance(0, 0, 0))
  }
}
