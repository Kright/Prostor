package me.kright.prostor.engine

import me.kright.prostor.glfw.{GlfwSuite, GlfwTestInput, GlfwWindow}
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

class FrameInputSuite extends GlfwSuite {
  private def withTwoWindows(body: (GlfwWindow, GlfwWindow) => Unit): Unit = withWindow { left =>
    withWindow { right =>
      glfw.poll()
      GlfwTestInput.enter(left, isInside = false)
      GlfwTestInput.enter(right, isInside = false)
      body(left, right)
    }
  }

  test("a key is down while it is in any of the windows; it is pressed once, a tap within one frame too") {
    withTwoWindows { (left, right) =>
      val windows = ArraySeq(left, right)
      val input = new FrameInput
      GlfwTestInput.key(left, GLFW_KEY_A, GLFW_PRESS)
      GlfwTestInput.key(right, GLFW_KEY_B, GLFW_PRESS)
      GlfwTestInput.key(right, GLFW_KEY_B, GLFW_RELEASE)
      input.read(windows)
      assert(input.isDown(GLFW_KEY_A) && input.wasPressed(GLFW_KEY_A) && !input.isDown(GLFW_KEY_B) && input.wasPressed(GLFW_KEY_B))

      glfw.poll()
      input.read(windows)
      assert(input.isDown(GLFW_KEY_A) && !input.wasPressed(GLFW_KEY_A) && !input.wasPressed(GLFW_KEY_B))
      GlfwTestInput.key(left, GLFW_KEY_A, GLFW_RELEASE)
      input.read(windows)
      assert(!input.isDown(GLFW_KEY_A))
    }
  }

  test("a button of a gamepad was pressed in the frame it goes down, and is down as long as it is held") {
    val input = new FrameInput
    val start = 1 << GLFW_GAMEPAD_BUTTON_START
    assert(input.pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X) == 0 && !input.pad.isConnected)
    val seen = for (buttons <- ArraySeq(0, start, start, 0)) yield {
      input.begin()
      input.pad.hold(buttons, Map(GLFW_GAMEPAD_AXIS_LEFT_X -> 1.0))
      (input.pad.wasPressed(GLFW_GAMEPAD_BUTTON_START), input.pad.isDown(GLFW_GAMEPAD_BUTTON_START))
    }
    assert(seen == ArraySeq((false, false), (true, true), (false, true), (false, false)))
    assert(input.pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X) == 1)

    input.pad.hold(start)
    input.begin()
    assert(input.pad.isDown(GLFW_GAMEPAD_BUTTON_START) && !input.pad.wasPressed(GLFW_GAMEPAD_BUTTON_START), "it is held on")
  }

  test("an axis is 1 by one key and -1 by the other, 0 by both, by none and while the keys are taken") {
    val input = new FrameInput
    def axis: Double = input.axis(plus = GLFW_KEY_D, minus = GLFW_KEY_A)
    assert(axis == 0)
    input.keys.set(GLFW_KEY_D, isDown = true)
    assert(axis == 1)
    input.areKeysTaken = true
    assert(axis == 0)
    input.areKeysTaken = false
    input.keys.set(GLFW_KEY_A, isDown = true)
    assert(axis == 0)
    input.keys.set(GLFW_KEY_D, isDown = false)
    assert(axis == -1)
  }

  test("letters, files, turns of the wheel and moves are those of all windows, for one frame") {
    withTwoWindows { (left, right) =>
      val windows = ArraySeq(left, right)
      val input = new FrameInput
      GlfwTestInput.typed(left, 'a')
      GlfwTestInput.typed(right, 'b')
      GlfwTestInput.drop(right, "/tmp/car.glb")
      GlfwTestInput.scroll(left, 0, 2)
      input.read(windows)
      assert(input.typed == "ab" && input.dropped == ArraySeq("/tmp/car.glb") && input.wheel == 2)
      glfw.poll()
      input.read(windows)
      assert(input.typed == "" && input.dropped.isEmpty && input.wheel == 0 && input.dx == 0)
    }
  }

  test("the place of the mouse is in pixels of the picture, which has `scale` for one of a window; its moves are those of the windows") {
    withTwoWindows { (left, right) =>
      val input = new FrameInput
      GlfwTestInput.enter(right, isInside = true)
      GlfwTestInput.move(right, 10, 20)
      GlfwTestInput.move(right, 14, 20)
      input.read(ArraySeq(left, right), scale = 0.5)
      assert(input.x == 0.5 * (left.width + right.mouse.x) && input.y == 0.5 * right.mouse.y && input.dx == right.mouse.dx && input.dx > 0)
    }
  }

  test("files that are dropped have their place, though the mouse was never let in: the program that drags them holds it") {
    withTwoWindows { (left, right) =>
      assume(glfwGetPlatform() != GLFW_PLATFORM_WAYLAND, "Wayland tells the place some frames later")
      val input = new FrameInput
      GlfwTestInput.move(right, 10, 20)
      GlfwTestInput.drop(right, "/tmp/car.glb")
      input.read(ArraySeq(left, right))
      assert(input.isMouseInside && input.x == left.width + right.mouse.x && input.y == right.mouse.y && input.y > 0)
    }
  }

  test("the mouse is captured by the window it is over, from the next frame on, and let go") {
    withTwoWindows { (left, right) =>
      val windows = ArraySeq(left, right)
      val input = new FrameInput
      GlfwTestInput.enter(right, isInside = true)
      input.capturesMouse = true
      input.read(windows)
      assert(!left.mouse.isCaptured && right.mouse.isCaptured)
      input.capturesMouse = false
      input.read(windows)
      assert(!right.mouse.isCaptured)
    }
  }

  test("controllers are looked for only when somebody asks") {
    val input = new FrameInput
    assert(input.controllers.isEmpty)
    withWindow { window =>
      input.read(ArraySeq(window))
      assert(input.controllers.forall(_.axes != null))
    }
  }
}
