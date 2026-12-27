package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.*
import me.kright.prostor.view.{DirectionalLight, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.light.Lamp
import me.kright.prostor.model.Placement
import me.kright.prostor.vulkan.VulkanValidation

import scala.collection.mutable
import scala.util.Using

class PlaneLampsSuite extends ExampleTests {
  test("the red lamp of a plane is seen from ahead to 110 degrees on its left, the green one so on its right, the white one behind them") {
    def candela(lamp: Lamp, degreesToTheLeft: Double): Double =
      lamp.beam.towards(Math.sin(Math.toRadians(degreesToTheLeft)), 0, Math.cos(Math.toRadians(degreesToTheLeft)))

    for (degrees <- 0 to 180 by 5; (own, other, side) <- Seq((PlaneLamps.left, PlaneLamps.right, 1), (PlaneLamps.right, PlaneLamps.left, -1))) {
      val seen = candela(own, side * degrees)
      if (degrees >= 5 && degrees <= 100) assert(seen > 20, s"$degrees")
      if (degrees >= 120) assert(seen < 0.1, s"$degrees")
      if (degrees >= 15) assert(candela(other, side * degrees) < 0.1, s"$degrees")
      val white = candela(PlaneLamps.tail, side * degrees)
      assert(if (degrees <= 100) white < 0.1 else degrees < 120 || white > 2.5, s"$degrees")
    }
  }

  cardTest("the lens of the headlight of a plane glows from ahead and somewhat aside, and is dark from above, from behind and when it is out") { card =>
    val dark = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, -1, 0), Illuminance(0, 0, 0)))
    val lens = PlaneShape.headlight.pose.origin
    val from = Seq("ahead" -> Pga3dVector(0, -0.4, 5), "aside" -> Pga3dVector(3, 0, 4), "above" -> Pga3dVector(0, 5, -0.5), "behind" -> Pga3dVector(0, 1, -5), "out" -> Pga3dVector(0, -0.4, 5))
    val nits = mutable.Map[String, Double]()
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(frames = from.size), environment = dark, types = IslandsGame.types, validation = VulkanValidation.Core,
      card = sameAs(card), cache = null)) { app =>
      val plane = app.build("plane")(PlaneModel())
      val lamps = new PlaneLamps(app.lights, plane)
      for ((name, way) <- from) {
        assert(app.nextFrame())
        lamps.show(areOn = name != "out", night = 1, seen = 1, seconds = 0.5)
        app.draw(app.look(Placement.looking(lens + way, lens).pose, fovY = 0.1))
        nits(name) = app.pixel(80, 45).radiance.g
      }
    }

    assert(nits("ahead") > 5e4 && nits("aside") > 500 && nits("ahead") > 50 * nits("aside"), s"$nits")
    assert(Seq("above", "behind", "out").forall(nits(_) < 1), s"$nits")
  }
}
