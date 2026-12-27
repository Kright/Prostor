package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.handle.{PlaceHandle, PlaceHandles}
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*

import scala.util.Using

class PlaceHandlesAppSuite extends ProstorAppTests {
  private val eye = OrbitView.looking(Pga3dPoint(1, 2, -5), Pga3dPoint(0, 0, 0))

  private def colorAt(app: ProstorApp, pixel: (x: Int, y: Int)): (r: Int, g: Int, b: Int) = {
    val rgba = shownBy(app).rgba(pixel.x, pixel.y)
    (r = rgba(0), g = rgba(1), b = rgba(2))
  }

  cardTest("they are seen through a wall, in their place, and light up under the mouse: with any scale of the picture any border, without perspective too") { card =>
    for (settings <- Seq(AppSettings(), AppSettings(scale = 0.5), AppSettings(scale = 1.5, border = 40)); isOrthographic <- Seq(false, true)) {
      Using.resource(headlessApp(card, frames = 20, width = 640, height = 400, start = settings)) { app =>
        app.build("wall")(Model(SolidMesh.box("wall", -3, -3, -2, 3, 3, -1.8), Material("wall", baseColor = LinearColor(0.4, 0.4, 0.4))))
        val handles = new PlaceHandles
        val camera = new OrbitCamera(eye)
        camera.isOrthographic = isOrthographic

        /** @return the pixel of the window where the tip of the arrow is that goes up */
        def turn(isUnderMouse: Boolean): (x: Int, y: Int) = {
          assert(app.nextFrame())
          val viewpoint = app.look(camera)
          val shown = app.canvas.withoutBorder(viewpoint).groups(0).cameras(0)
          val radius = handles.size / 2 * shown.window.height * (Pga3dPoint(0, 0, 0) - shown.eye).antiDotI(shown.axisForward)
          val tip = shown.placeOf(Pga3dPoint(0, 1.25 * radius, 0)).get
          app.input.x = if (isUnderMouse) tip.x * app.width else 3
          app.input.y = if (isUnderMouse) tip.y * app.height else 3
          handles.follow(Placement.id, viewpoint, app.input)
          handles.draw(app.lines, viewpoint)
          app.draw(viewpoint)
          (x = (tip.x * 640).toInt, y = (tip.y * 400).toInt)
        }

        val tip = turn(isUnderMouse = false)
        val green = colorAt(app, tip)
        assert(handles.handle == null && green.g > 1.5 * green.r && green.g > 1.5 * green.b, settings)
        turn(isUnderMouse = true)
        val yellow = colorAt(app, tip)
        assert(handles.handle == PlaceHandle.MoveY && yellow.r > 1.5 * yellow.b && yellow.g > 1.5 * yellow.b, settings)
      }
    }
  }
}
