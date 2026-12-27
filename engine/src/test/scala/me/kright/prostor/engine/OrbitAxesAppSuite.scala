package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.{OrbitAxes, OrbitCamera, OrbitGrip, OrbitSide, OrbitView}
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

class OrbitAxesAppSuite extends ProstorAppTests {
  private val first = OrbitView(Pga3dPoint(0, 0, 0), distance = 5, yaw = Math.PI - 0.6, pitch = -0.4)
  private val wide = 800
  private val high = 500

  /** @param start with a scale of the picture */
  private def withAxes(card: me.kright.prostor.vulkan.VulkanPhysicalDevice, start: AppSettings = AppSettings())(body: AxesHand => Unit): Unit =
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = wide, height = high, panels = true, start = start))(app => body(new AxesHand(app, new OrbitCamera(first))))

  cardTest("a click on a ball goes to its side, once more to the opposite one, with any scale of the picture; the program sees none of these clicks") { card =>
    for (start <- Seq(AppSettings(), AppSettings(scale = 0.5), AppSettings(scale = 1.5))) withAxes(card, start) { hand =>
      for (side <- OrbitSide.values) {
        hand.camera.view = first
        hand.turn()
        hand.aim(OrbitGrip.at(side))
        hand.click()
        assert(OrbitSide.of(hand.camera.view) == side && hand.axes.name == s"$side Orthographic", start)
        hand.aim(OrbitGrip.at(side))
        hand.click()
        assert(OrbitSide.of(hand.camera.view) == side.opposite, start)
      }
      assert(hand.clicksLeft == 0)
    }
  }

  cardTest("a drag goes round and holds the mouse, the buttons come nearer and go aside; a click beside is the program's") { card =>
    withAxes(card) { hand =>
      hand.turn()
      hand.aim(OrbitGrip.Top)
      hand.drag(dx = 50, dy = 20)
      assert(Math.abs(hand.camera.view.yaw - first.yaw - 50 * hand.camera.radiansPerPixel) < 1e-9 && hand.camera.view.pitch < first.pitch && hand.axes.name == "User Perspective")
      assert(hand.heldTurns > 0 && !hand.app.input.capturesMouse)

      hand.camera.view = first
      hand.aim(OrbitGrip.Zoom)
      hand.drag(dx = 0, dy = -30)
      assert(hand.camera.view.distance < 0.9 * first.distance && hand.camera.view.forward == first.forward)

      hand.camera.view = first
      hand.aim(OrbitGrip.Aside)
      hand.drag(dx = 40, dy = 0)
      assert((hand.camera.view.target - first.target).antiDotI(first.pose.axisX) > 0.1 && hand.camera.view.forward == first.forward, "the scene goes with the mouse, whose left is axisX")
      assert(hand.clicksLeft == 0)

      hand.camera.view = first
      hand.x = 100
      hand.y = 300
      hand.click()
      assert(hand.clicksLeft == 1 && hand.axes.under == null && hand.camera.view == first)
    }
  }

  cardTest("under a main menu bar the axes stand lower by as much as it is high") { card =>
    withAxes(card) { hand =>
      hand.turn()
      val before = hand.axes.placeOf(OrbitGrip.Top)
      var bar = 0.0
      hand.beside = () => if (ImGui.beginMainMenuBar()) {
        bar = ImGui.getWindowHeight
        ImGui.endMainMenuBar()
      }
      hand.turn()
      hand.turn()
      val under = hand.axes.placeOf(OrbitGrip.Top)
      assert(bar > 10 && under.x == before.x && Math.abs(under.y - before.y - bar) < 1e-6)
    }
  }

  cardTest("the last button, clicked and not dragged, takes the perspective away and gives it back, and its picture is that of now") { card =>
    withAxes(card) { hand =>
      def button: Seq[Seq[Int]] = {
        val place = hand.axes.placeOf(OrbitGrip.Perspective)
        val pixels = shownBy(hand.app)
        for (y <- -8 to 8; x <- -8 to 8) yield pixels.rgba(place.x.toInt + x, place.y.toInt + y)
      }

      hand.turn()
      hand.aim(OrbitGrip.Perspective)
      hand.turn()
      val before = button
      hand.click()
      assert(hand.camera.isOrthographic && hand.axes.name == "User Orthographic" && hand.camera.view == first && button != before)
      hand.drag(dx = 30, dy = 10)
      assert(hand.camera.isOrthographic && hand.camera.view == first)
      hand.aim(OrbitGrip.Perspective)
      hand.click()
      assert(!hand.camera.isOrthographic && hand.axes.name == "User Perspective" && hand.clicksLeft == 0)
    }
  }

  cardTest("the balls have the colours of the handles, what is nearer covers what is farther, and a panel at the right moves all") { card =>
    withAxes(card) { hand =>
      hand.turn()
      hand.turn()
      def at(grip: OrbitGrip, beside: Double): (r: Int, g: Int, b: Int) = {
        val place = hand.axes.placeOf(grip)
        val rgba = shownBy(hand.app).rgba(place.x.toInt, (place.y - beside).toInt)
        (r = rgba(0), g = rgba(1), b = rgba(2))
      }
      // over the letter
      val (x, y, z) = (at(OrbitGrip.Right, 7), at(OrbitGrip.Top, 7), at(OrbitGrip.Front, 7))
      assert(x.r > 2 * x.g && x.r > 2 * x.b && y.g > 1.5 * y.r && y.g > 2 * y.b && z.b > 1.5 * z.r && z.b > 1.5 * z.g, (x, y, z))
      hand.camera.view = first.copy(yaw = Math.PI, pitch = 0)
      hand.turn()
      hand.aim(OrbitGrip.Back)
      hand.turn()
      assert(hand.axes.under == OrbitGrip.Front)
      val before = hand.axes.placeOf(OrbitGrip.Front)
      hand.axes.right = 200
      hand.turn()
      assert(hand.axes.placeOf(OrbitGrip.Front).x == before.x - 200 && hand.axes.under == null)
    }
  }
}


/** Who moves the mouse over [[OrbitAxes]]. */
final class AxesHand(val app: ProstorApp, val camera: OrbitCamera) {
  val axes = new OrbitAxes(app, camera)
  var x, y = 5.0
  /** presses that the axes have left to the program */
  var clicksLeft = 0
  /** in which the mouse was held */
  var heldTurns = 0
  /** panels of the program */
  var beside: () => Unit = () => ()
  private var isDown = false

  def turn(dx: Double = 0, dy: Double = 0): Unit = {
    x += dx
    y += dy
    assert(app.nextFrame())
    val input = app.input
    input.begin()
    input.x = x
    input.y = y
    input.dx = dx * app.windowShare
    input.dy = dy * app.windowShare
    input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown)
    camera.follow(input, dt = 0.05, app.height)
    axes.follow()
    if (input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) clicksLeft += 1
    if (input.capturesMouse) heldTurns += 1
    beside()
    axes.draw("chosen")
    app.draw(app.look(camera))
  }

  def aim(grip: OrbitGrip): Unit = {
    val place = axes.placeOf(grip)
    x = place.x
    y = place.y
    turn()
  }

  /** and the glide is over */
  def click(): Unit = {
    drag(0, 0)
    for (_ <- 0 until 6) turn()
  }

  def drag(dx: Double, dy: Double): Unit = {
    isDown = true
    turn()
    turn(dx, dy)
    isDown = false
    turn()
  }
}
