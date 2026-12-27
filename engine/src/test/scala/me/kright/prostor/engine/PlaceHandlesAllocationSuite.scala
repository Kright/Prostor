package me.kright.prostor.engine

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.handle.{HandleCone, HandleShapes, PlaceHandle}
import me.kright.prostor.model.Placement
import me.kright.prostor.vulkan.VulkanAllocationTests
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

class PlaceHandlesAllocationSuite extends ProstorAppTests, VulkanAllocationTests {
  cardTest("handles allocate nothing, neither under the mouse nor while one is held") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 640, height = 400)) { app =>
      import app.given
      app.nextFrame()
      val viewpoint = app.look(Placement.looking(Pga3dPoint(1, 2, -5), Pga3dPoint(0, 0, 0)).pose)
      val hand = new TestHand(viewpoint, Placement.id)

      def requireNothing(): Unit = requireAtMost(bytes = 0) { _ =>
        for (i <- FastRange(10)) {
          hand.input.x += (if (i % 2 == 0) 8 else -8)
          hand.handles.follow(hand.thing, viewpoint, hand.input)
          hand.handles.draw(app.lines, viewpoint)
          app.lines.clear()
        }
      }

      hand.turn((x = 320, y = 200), isDown = false)
      requireNothing()
      assert(hand.handles.handle != null)
      for (way <- Seq(Pga3dVector(0, 1.1, 0), Pga3dVector(0.55, 0, 0.55), Pga3dVector(-Math.sin(0.5), 0, -Math.cos(0.5)), Pga3dVector(0, 0, 0))) {
        hand.drag(hand.pixel(Pga3dPoint(0, 0, 0) + way * hand.radius))
        hand.input.mouseButtons.begin()
        withClue(hand.handles.text)(requireNothing())
        assert(hand.handles.isHeld)
        hand.letGo()
      }

      hand.size = Pga3dVector(1, 1, 1)
      hand.turn((x = 300, y = 180), isDown = false)
      requireNothing()
      hand.drag(hand.pixel(Pga3dPoint(0, 0, 0) + Pga3dVector(0, HandleShapes.ballsFrom, 0) * hand.radius))
      hand.input.mouseButtons.begin()
      withClue(hand.handles.text)(requireNothing())
      assert(hand.handles.handle == PlaceHandle.PullY && hand.handles.isHeld)
      hand.letGo()

      hand.size = null
      hand.thing = Placement.at(0, 0, 0, pitch = -Math.PI / 2)
      hand.cone = HandleCone(angle = 0.7, length = 3)
      hand.turn((x = 300, y = 180), isDown = false)
      requireNothing()
      hand.drag(hand.pixel(hand.ballOfCone))
      hand.input.mouseButtons.begin()
      withClue(hand.handles.text)(requireNothing())
      assert(hand.handles.handle == PlaceHandle.OpenCone && hand.handles.isHeld)
      hand.letGo()

      hand.handles.byKeys = true
      hand.handles.stretches = true
      for (keys <- Seq(Seq(GLFW_KEY_G), Seq(GLFW_KEY_S, GLFW_KEY_X), Seq(GLFW_KEY_G, GLFW_KEY_X), Seq(GLFW_KEY_R), Seq(GLFW_KEY_S), Seq(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2))) {
        hand.press(keys*)
        withClue(hand.handles.text)(requireNothing())
        assert(hand.handles.isHeld)
        hand.press(GLFW_KEY_ESCAPE)
      }
    }
  }
}
