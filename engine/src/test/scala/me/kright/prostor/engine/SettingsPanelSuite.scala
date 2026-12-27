package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.panel.SettingsPanel
import me.kright.prostor.light.ShadowFilter

import scala.collection.mutable
import scala.util.Using

class SettingsPanelSuite extends ProstorAppTests {
  cardTest("clicks all over the panel give each value that is offered, those the card has not are not there, and the picture follows") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 520, height = 980, panels = true, hasRays = true)) { app =>
      val panel = new SettingsPanel(app)
      val start = app.settings
      val seen = mutable.HashSet[AppSettings]()

      def turn(x: Int, y: Int, isDown: Boolean): Unit = {
        ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        assert(app.picture.samples == app.settings.samples && app.picture.colorFormat == app.settings.color && app.width == Math.round(520 * app.settings.scale))
        val drawnSooner = app.settings.copy(samples = start.samples, scale = start.scale, light = app.settings.light.copy(sun = start.light.sun))
        app.settings = drawnSooner
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(520f, 970f)
        if (ImGui.begin("settings")) panel.draw()
        ImGui.end()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
        assert(app.settingsFailure == null)
        seen += app.settings
      }

      for (y <- 24 until 960 by 12; x <- 8 until 520 by 12; isDown <- Seq(true, false)) turn(x, y, isDown)
      turn(519, 969, isDown = false)
      val limits = app.limits
      for (color <- limits.colors) assert(seen.exists(_.color == color))
      assert(limits.colors.flatMap(limits.samples).toSet == seen.map(_.samples).toSet)
      assert(seen.map(_.scale) == Set(0.5, 0.7, 1.0, 1.5, 2.0) && seen.map(_.lodPixels) == Set(0.5, 1.0, 2.0, 4.0) && seen.map(_.lodBand) == Set(0.0, 0.01, 0.02, 0.05) && seen.map(_.vsync) == Set(true, false))
      assert(seen.map(_.border) == Set(0, 16, 64) && seen.map(_.variableRate) == Set(true, false) && seen.map(_.rateLimit) == Set(0.0, 30.0, 60.0, 90.0, 120.0))
      assert(seen.map(_.eye.age) == Set(20.0, 25.0, 30.0, 40.0, 50.0, 60.0) && seen.map(_.eye.pigmentation) == Set(0.0, 0.5, 1.0, 1.2))
      assert(seen.map(_.eye.glare) == Set(0.0, 0.5, 1.0, 3.0, 10.0) && seen.map(_.hidesBands) == Set(true, false) && seen.map(_.skipsCovered) == Set(true, false))
      assert(seen.map(_.light.sun).map(sun => if (sun == null) 0 else sun.side) == Set(0, 1024, 2048, 4096))
      assert(seen.map(_.light.lamps).map(lamps => if (lamps == null) 0 else lamps.megabytes) == Set(0, 32, 80, 128, 256))
      assert(seen.map(_.light.sun).filter(_ != null).map(_.nn.levels) == Set(3, 5, 7) && seen.map(_.light.sun).filter(_ != null).map(_.nn.leastLux) == Set(0.0, 1.0) && seen.map(_.light.precise.nn.lampSide) == Set(1024, 2048, 4096))
      assert(ShadowFilter.values.forall(filter => seen.exists(one => one.light.withFilter(filter) == one.light)))
      if (limits.hasRays) assert(seen.map(_.rays.perPixel) == Set(0, 1, 2, 4) && seen.map(_.rays.hasGlass) == Set(true, false))
      assert(seen.map(_.eye.toLight) == Set(0.2, 0.7, 2.0) && seen.map(_.eye.toDark) == Set(1.0, 4.0, 15.0) && seen.map(_.eye.leastNits) == Set(1e-5, 0.1, 1.0))
      assert(seen.map(_.eye.dayRise) == Set(0.0, 0.3, 0.6) && seen.map(_.eye.brightBias) == Set(0.0, 0.5, 1.0) && seen.map(_.eye.highlightsFrom) == Set(0.2, 0.3, 0.45, 0.6, 0.9))
      assert(seen.map(_.eye.slowWithin) == Set(0.0, 1.0, 2.0, 3.0))
      assert(seen.map(_.eye.colorShare) == Set(0.0, 0.25, 0.5, 0.75, 1.0) && seen.map(_.eye.toColor) == Set(1.0, 10.0, 60.0))
    }
  }

  cardTest("pieces of meshes have a switch in an app that is made with them, and in no other") { card =>
    def seenIn(hasMeshlets: Boolean): Set[Boolean] = Using.resource(headlessApp(card, frames = Int.MaxValue, width = 520, height = 500, panels = true, hasMeshlets = hasMeshlets)) { app =>
      val panel = new SettingsPanel(app)
      val start = app.settings
      val seen = mutable.HashSet[Boolean]()
      // the switches are at the left; what is changed is put back, so that nothing else is made anew
      for (y <- 100 until 400 by 6; isDown <- Seq(true, false)) {
        ImGui.getIO.addMousePosEvent(16f, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(520f, 490f)
        if (ImGui.begin("settings")) panel.draw()
        ImGui.end()
        seen += app.settings.cullsMeshlets
        app.settings = start
        app.draw(app.look(Pga3dMotor.id))(_ => ())
      }
      seen.toSet
    }

    assert(seenIn(hasMeshlets = true) == Set(true, false) && seenIn(hasMeshlets = false) == Set(true))
  }
}
