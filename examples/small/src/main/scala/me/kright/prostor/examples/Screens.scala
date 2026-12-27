package me.kright.prostor.examples

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.panel.{MonitorsPanel, PanelPlace, ScreenPanel}
import me.kright.prostor.model.*
import me.kright.prostor.tone.ScreenChart
import me.kright.prostor.sky.{EarthSky, SkyClock}

import scala.util.Using

/** What a screen can show, and its settings: cards of white, grey and red, lamps from 100 to 100 000 cd/m² before a low sun, at an hour that a slider
 * changes, and the charts to set the screen by, and the monitors where there are three: F11 goes over them. The settings are told when it ends. */
@main def screens(options: String*): Unit = {
  val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 19)
  val sky = new EarthSky(clock)
  Using.resource(new ProstorApp("Screens", 1280, 800, HeadlessRun.of(options), inspector = true, environment = sky)) { app =>
    playScreens(app, clock)
    println(app.settings.text)
  }
}

/** @param clock of its sky */
def playScreens(app: ProstorApp, clock: SkyClock): Unit = {
  import app.given

  def stand(name: String, x: Double, y: Double, material: Material): Unit = {
    val box = Pga3dAABB(Pga3dPoint(x - 0.4, y, 0), Pga3dPoint(x + 0.4, y + 0.8, 0.1))
    app.build(name)(Model(SolidMesh.box(name, box), material))
  }

  val ground = Pga3dAABB(Pga3dPoint(-30, -0.2, -30), Pga3dPoint(30, 0, 30))
  app.build("ground")(Model(SolidMesh.box("ground", ground), Material("ground", baseColor = LinearColor(0.2, 0.2, 0.2), roughness = 0.9)))
  val cards = Seq("white" -> LinearColor(0.9, 0.9, 0.9), "grey" -> LinearColor(0.18, 0.18, 0.18), "red" -> LinearColor(0.6, 0.02, 0.02))
  for (((name, color), i) <- cards.zipWithIndex) stand(name, x = i - 1, y = 0, Material(name, baseColor = color, roughness = 0.9))
  for (i <- 0 to 6) {
    val light = 100 * Math.pow(10, i * 0.5)
    stand(s"lamp $i", x = i - 3, y = 1.2, Material(s"lamp $i", baseColor = LinearColor.black, emission = LinearColor(light, light * 0.8, light * 0.5)))
  }

  val panel = new ScreenPanel(app, app.windows(0))
  val eye = new AppEye(app)
  val monitorsPanel = new MonitorsPanel(app)
  val chart = app.scope(new ScreenChart(app.glsl))
  val (panelPlace, monitorsPlace) = (new PanelPlace(app), new PanelPlace(app))
  val camera = new FlyingCamera(Pga3dPoint(0, 1.6, -6))

  val hour = new Array[Float](1)

  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    panelPlace.next(60f, 60f, 420f, 340f)
    if (ImGui.begin("Screen")) {
      panel.draw()
      ImGui.separator()
      val showsChart = app.canvas.tone eq chart
      if (ImGui.checkbox("chart", showsChart)) app.canvas.tone = if (showsChart) eye.tone else chart
      // the panel of the sky changes it too
      hour(0) = clock.solarHour.toFloat
      if (ImGui.sliderFloat("hour by the sun", hour, 4f, 23f)) clock.solarHour = hour(0)
    }
    ImGui.end()
    monitorsPlace.next(20f, 380f, 420f, 400f)
    if (ImGui.begin("Monitors before you")) monitorsPanel.draw()
    ImGui.end()
    app.draw(app.look(camera.pose))
  }
}
