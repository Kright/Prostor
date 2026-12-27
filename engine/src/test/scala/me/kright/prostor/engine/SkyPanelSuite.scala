package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.panel.SkyPanel
import me.kright.prostor.sky.{Clouds, EarthSky, Heavens, SkyClock}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import scala.collection.mutable
import scala.util.Using

class SkyPanelSuite extends ProstorAppTests {
  private def skyApp(card: VulkanPhysicalDevice, sky: EarthSky): ProstorApp =
    new ProstorApp("test", 400, 460, new HeadlessRun(Int.MaxValue), panels = true, environment = sky, validation = VulkanValidation.Core, card = sameAs(card), cache = null)

  cardTest("clicks all over the panel change the time by hand, which the program can have back, and the clouds; the sky is that of the clock") { card =>
    val clock = new SkyClock(latitude = 0.7, dayOfYear = 100, solarHour = 12, pace = 36)
    val clouds = Clouds(cover = 0.3)
    val sky = new EarthSky(clock, clouds = clouds)
    Using.resource(skyApp(card, sky)) { app =>
      val panel = new SkyPanel(sky)
      val times = mutable.ArrayBuffer[(hour: Double, day: Int, latitude: Double, pace: Double, isByHand: Boolean, hasOwnMoon: Boolean)]()
      val skies = mutable.HashSet[Clouds]()

      def turn(x: Int, y: Int, isDown: Boolean): Unit = {
        ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(400f, 450f)
        if (ImGui.begin("sky")) panel.draw()
        ImGui.end()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
        sky.advance(0)
        assert(sky.heavens eq clock.heavens)
        times += ((clock.solarHour, clock.dayOfYear, clock.latitude, clock.pace, clock.isByHand, clock.moonPhase != null))
        skies += sky.clouds.nn
      }

      turn(399, 459, isDown = false)
      assert(!clock.isByHand && clock.solarHour == 12 && sky.clouds.equals(clouds))
      for (y <- 26 until 440 by 12; x <- 12 to 232 by 20; isDown <- Seq(true, false)) turn(x, y, isDown)
      assert(times.map(_.hour).distinct.size > 3 && times.map(_.day).distinct.size > 3 && times.map(_.latitude).distinct.size > 3)
      assert(Set(0.0, 1.0, 60.0).subsetOf(times.map(_.pace).toSet) && times.map(_.hasOwnMoon).toSet.size == 2)
      assert(times.zip(times.tail).exists((before, after) => before.isByHand && !after.isByHand), "the button gives it back")
      for (number <- Seq[Clouds => Double](_.cover, _.base, _.thickness, _.wind.x, _.wind.z, _.seed, _.high.cover)) assert(skies.map(number).size > 2)
    }
  }

  cardTest("a sky whose program sets the hour itself keeps it, and the panel says so") { card =>
    val sky = new EarthSky(Heavens.over(0.7, 100, 12))
    Using.resource(skyApp(card, sky)) { app =>
      val before = sky.heavens
      for (_ <- 0 until 3) {
        assert(app.nextFrame())
        if (ImGui.begin("sky")) new SkyPanel(sky).draw()
        ImGui.end()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
      }
      assert(sky.heavens eq before)
    }
  }
}
