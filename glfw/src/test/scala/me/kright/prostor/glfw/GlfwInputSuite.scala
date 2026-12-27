package me.kright.prostor.glfw

import me.kright.prostor.glfw.GlfwTestInput.*
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWKeyCallback

/** of hidden windows, told by [[GlfwTestInput]] */
class GlfwInputSuite extends GlfwSuite {
  test("a key is down until it is released, and was pressed for one frame, a tap within a frame too") {
    withWindow { window =>
      val keys = window.keys
      glfw.poll()
      key(window, GLFW_KEY_W, GLFW_PRESS)
      key(window, GLFW_KEY_SPACE, GLFW_PRESS)
      key(window, GLFW_KEY_SPACE, GLFW_RELEASE)
      key(window, GLFW_KEY_UNKNOWN, GLFW_PRESS)
      assert(keys.isDown(GLFW_KEY_W) && keys.wasPressed(GLFW_KEY_W))
      assert(!keys.isDown(GLFW_KEY_SPACE) && keys.wasPressed(GLFW_KEY_SPACE))
      glfw.poll()
      key(window, GLFW_KEY_W, GLFW_REPEAT)
      assert(keys.isDown(GLFW_KEY_W) && !keys.wasPressed(GLFW_KEY_W) && !keys.wasPressed(GLFW_KEY_SPACE))
      key(window, GLFW_KEY_W, GLFW_RELEASE)
      assert(!keys.isDown(GLFW_KEY_W) && !keys.wasPressed(GLFW_KEY_W))
      assert((0 until keys.count).forall(!keys.isDown(_)))
    }
  }

  test("the mouse: its place, the sums of its moves and its wheel in a frame, its buttons; coming into the window is no move") {
    withWindow { window =>
      val mouse = window.mouse
      glfw.poll()
      enter(window, isInside = true)
      move(window, 10, 20)
      assert(mouse.isInside && (mouse.x, mouse.y) == (10.0, 20.0) && (mouse.dx, mouse.dy) == (0.0, 0.0))
      move(window, 13, 18)
      move(window, 14, 14)
      scroll(window, 0, 1)
      scroll(window, 0.5, 1.5)
      button(window, GLFW_MOUSE_BUTTON_RIGHT, GLFW_PRESS)
      assert((mouse.x, mouse.y) == (14.0, 14.0) && (mouse.dx, mouse.dy) == (4.0, -6.0) && (mouse.wheelX, mouse.wheelY) == (0.5, 2.5))
      assert(mouse.buttons.isDown(GLFW_MOUSE_BUTTON_RIGHT) && mouse.buttons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT) && !mouse.buttons.isDown(GLFW_MOUSE_BUTTON_LEFT))
      glfw.poll()
      assert((mouse.x, mouse.y) == (14.0, 14.0) && (mouse.dx, mouse.dy) == (0.0, 0.0) && (mouse.wheelX, mouse.wheelY) == (0.0, 0.0))
      assert(mouse.buttons.isDown(GLFW_MOUSE_BUTTON_RIGHT) && !mouse.buttons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT))
      enter(window, isInside = false)
      enter(window, isInside = true)
      move(window, 60, 1)
      assert((mouse.x, mouse.y) == (60.0, 1.0) && (mouse.dx, mouse.dy) == (0.0, 0.0))
    }
  }

  test("a captured mouse goes on from where it is, and leaves the window without a jump") {
    withWindow { window =>
      val mouse = window.mouse
      glfw.poll()
      mouse.isCaptured = true
      assert(mouse.isCaptured && glfwGetInputMode(window.handle, GLFW_CURSOR) == GLFW_CURSOR_DISABLED && (mouse.dx, mouse.dy) == (0.0, 0.0))
      val x = mouse.x
      move(window, x + 5000, mouse.y)
      enter(window, isInside = true)
      move(window, x + 5003, mouse.y)
      assert((mouse.x, mouse.dx, mouse.dy) == (x + 5003, 5003.0, 0.0))
      mouse.isCaptured = false
      assert(!mouse.isCaptured && glfwGetInputMode(window.handle, GLFW_CURSOR) == GLFW_CURSOR_NORMAL && mouse.dx == 5003.0)
    }
  }

  test("letters typed and files dropped are there for one frame") {
    withWindow { window =>
      glfw.poll()
      for (codePoint <- "дa\uD83D\uDE00".codePoints.toArray) typed(window, codePoint)
      drop(window, "/tmp/one.glb", "/tmp/два.png")
      drop(window, "/tmp/three.glb")
      assert(window.typed == "дa\uD83D\uDE00")
      assert(window.dropped == Seq("/tmp/one.glb", "/tmp/два.png", "/tmp/three.glb"))
      glfw.poll()
      assert(window.typed.isEmpty && window.dropped.isEmpty)
    }
  }

  test("two windows have an input each, one poll begins both anew") {
    withWindow { first =>
      withWindow { second =>
        glfw.poll()
        key(first, GLFW_KEY_A, GLFW_PRESS)
        key(second, GLFW_KEY_B, GLFW_PRESS)
        assert(first.keys.wasPressed(GLFW_KEY_A) && !first.keys.wasPressed(GLFW_KEY_B) && !second.keys.wasPressed(GLFW_KEY_A) && second.keys.wasPressed(GLFW_KEY_B))
        glfw.poll()
        assert(!first.keys.wasPressed(GLFW_KEY_A) && !second.keys.wasPressed(GLFW_KEY_B))
      }
    }
  }

  test("a callback of one's own that calls the one before it, as the backend of imgui does, takes nothing from the state") {
    withWindow { window =>
      var heard = 0
      val before = glfwSetKeyCallback(window.handle, null).nn
      val own = GLFWKeyCallback.create { (handle, key, scancode, action, mods) =>
        heard += 1
        before.invoke(handle, key, scancode, action, mods)
      }
      glfwSetKeyCallback(window.handle, own)
      glfw.poll()
      key(window, GLFW_KEY_W, GLFW_PRESS)
      assert(heard == 1 && window.keys.wasPressed(GLFW_KEY_W))
      before.free()
    }
  }

  test("a window that a test has alone hears what is told and not its display, and both as before after it") {
    withWindow { window =>
      val ofDisplay = glfwSetCursorPosCallback(window.handle, null).nn
      glfwSetCursorPosCallback(window.handle, ofDisplay)
      alone(window) {
        move(window, 20, 30)
        val heard = glfwSetCursorPosCallback(window.handle, null).nn
        glfwSetCursorPosCallback(window.handle, heard)
        heard.invoke(window.handle, 80, 50)
        assert((window.mouse.x, window.mouse.y) == (20.0, 30.0))
      }
      ofDisplay.invoke(window.handle, 80, 50)
      assert((window.mouse.x, window.mouse.y) == (80.0, 50.0))
      move(window, 20, 30)
      assert(window.mouse.x == 20)
    }
  }

  test("controllers: each that is plugged in has a name, and axes within -1 and 1") {
    glfw.poll()
    val controllers = new GlfwControllers(glfw)
    controllers.read()
    val connected = controllers.connected
    if (connected.isEmpty) cancel("no controller is plugged in")
    info(connected.mkString("; "))
    for (_ <- 0 until 10) {
      glfw.poll()
      controllers.read()
    }
    assert(controllers.connected eq connected)
    assert(connected.forall(controller => controller.name.nonEmpty && controller.guid.length == 32))
    assert(connected.forall(_.axes.forall(axis => axis >= -1f && axis <= 1f)))
    assert(connected.forall(controller => (0 until controller.buttons.count).forall(!controller.buttons.wasPressed(_))))
  }
}
