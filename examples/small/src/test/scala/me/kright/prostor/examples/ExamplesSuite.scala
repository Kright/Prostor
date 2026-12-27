package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{FlyingCamera, OrbitView}
import me.kright.prostor.tone.Screen
import me.kright.prostor.sky.{EarthSky, SkyClock}
import me.kright.prostor.vulkan.{VulkanSignal, VulkanValidation}
import me.kright.prostor.view.{DisplayArea, Displays, SeenPixel}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the small programs, without a window */
class ExamplesSuite extends ExampleTests {
  cardTest("hello: a painted box over a floor under a sky") { card =>
    Using.resource(exampleApp(card, new HeadlessRun(30))) { app =>
      playHello(app)
      val box = app.pixel(240, 125)
      assert(isRed(box.radiance) && box.distance < 5.2)
      val floor = app.pixel(240, 250)
      assert(!isRed(floor.radiance) && Math.abs(floor.place.nn.y) < 0.02)
      assert(app.pixel(5, 5).isBackground)
    }
  }

  cardTest("evening: the space bar makes the box jump, the arrows push it, and it is seen between lanterns that have no file") { card =>
    val run = new HeadlessRun(40, script = { (frame, input) =>
      input.keys.set(GLFW_KEY_SPACE, isDown = frame == 5)
      input.keys.set(GLFW_KEY_LEFT, isDown = frame > 5)
    })
    val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 12)
    val sky = new EarthSky(clock)
    Using.resource(exampleApp(card, run, sky)) { app =>
      playEvening(app, sky, models = Path.of("no such folder"))
      val box = app.scene.node("box").places(0).pose.origin
      assert(box.x > 1 && box.y > 1)
    }
  }

  cardTest("handles: the mouse takes a box by its arrow and puts it aside, Ctrl+Z brings it back") { card =>
    val camera = new FlyingCamera(Pga3dPoint(2, 3, -6))
    camera.lookAt(Pga3dPoint(0, 0.5, 0))
    val hand = new TestHand(Displays.single(1, 480 / 270.0).viewpoint(camera.pose, ArraySeq(DisplayArea(0, 0, 480, 270))), Placement.id)
    val taken = Pga3dPoint(1.2 * hand.radius, 0, 0)

    def placeAfter(frames: Int): Pga3dVector = {
      val run = new HeadlessRun(frames, script = { (frame, input) =>
        val mouse = hand.pixel(if (frame < 4) taken else taken + Pga3dVector(1.5, 0, 0))
        input.x = mouse.x
        input.y = mouse.y
        input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown = frame > 1 && frame < 6)
        input.keys.set(GLFW_KEY_LEFT_CONTROL, isDown = frame == 10)
        input.keys.set(GLFW_KEY_Z, isDown = frame == 10)
      })
      Using.resource(exampleApp(card, run)) { app =>
        playHandles(app)
        app.scene.node("box").places(0).pose.origin - Pga3dPoint(0, 0, 0)
      }
    }

    assert(placeAfter(3).norm == 0)
    assert((placeAfter(7) - Pga3dVector(1.5, 0, 0)).norm < 1e-6)
    assert(placeAfter(12).norm == 0)
  }

  cardTest("handles: G X 2 Enter moves the box by two metres; with Shift and a click two of them turn about their middle, and that is one step back") { card =>
    val viewpoint = Displays.single(1, 480 / 270.0).viewpoint(OrbitView.looking(Pga3dPoint(2, 3, -6), Pga3dPoint(0, 0.5, 0)).pose, ArraySeq(DisplayArea(0, 0, 480, 270)))
    val other = new TestHand(viewpoint, Placement.id).pixel(Pga3dPoint(-2.5, 0.5, 0))

    def placesAfter(frames: Int, isTwo: Boolean, keys: Int*): ArraySeq[Placement] = {
      val run = new HeadlessRun(frames, script = { (frame, input) =>
        input.x = other.x
        input.y = other.y
        input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown = isTwo && frame == 3)
        input.keys.set(GLFW_KEY_LEFT_SHIFT, isDown = isTwo && frame == 3)
        for (key <- keys.distinct) input.keys.set(key, isDown = frame >= 6 && frame % 2 == 0 && keys.lift((frame.toInt - 6) / 2).contains(key))
        if (frame >= 30) for (key <- ArraySeq(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_Z)) input.keys.set(key, isDown = frame == 30)
      })
      Using.resource(exampleApp(card, run)) { app =>
        playHandles(app)
        ArraySeq("box", "right box").map(app.scene.node(_).places(0))
      }
    }

    val before = placesAfter(4, isTwo = false)
    val moved = placesAfter(18, isTwo = false, GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2, GLFW_KEY_ENTER)
    assert((moved(0).pose.origin - Pga3dPoint(2, 0, 0)).norm < 1e-12 && moved(1) == before(1))
    val turn = Seq(GLFW_KEY_R, GLFW_KEY_Y, GLFW_KEY_1, GLFW_KEY_8, GLFW_KEY_0, GLFW_KEY_ENTER)
    val turned = placesAfter(24, isTwo = true, turn*)
    assert((turned(0).pose.origin - before(1).pose.origin).norm < 1e-9 && (turned(1).pose.origin - before(0).pose.origin).norm < 1e-9)
    assert((turned(0).pose.axisZ + before(0).pose.axisZ).norm < 1e-9)
    assert(placesAfter(32, isTwo = true, turn*) == before)
  }

  cardTest("gallery: a painting is before the camera, and another gallery is made on N") { card =>
    def painting(frames: Int, script: (Long, FrameInput) => Unit): ArraySeq[SeenPixel] =
      Using.resource(exampleApp(card, new HeadlessRun(frames, dt = 1e-6, script = script))) { app =>
        playGallery(app, side = 64)
        ArraySeq((230, 130), (250, 140), (240, 150)).map((x, y) => app.pixel(x, y))
      }

    val first = painting(2, (_, _) => ())
    assert(first.forall(_.distance < 4))
    val second = painting(3, (frame, input) => if (frame == 2) input.keys.set(GLFW_KEY_N, isDown = true))
    assert(second.forall(_.distance < 4) && second.map(_.radiance) != first.map(_.radiance))
  }

  cardTest("screens: lamps shine with the light they are made of, before a window of HDR") { card =>
    val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 19)
    Using.resource(new ProstorApp("test", 480, 300, new HeadlessRun(20), panels = true, environment = new EarthSky(clock),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      app.settings = app.settings.withScreen(app.windows(0).display, Screen(VulkanSignal.Hdr10, peak = 1000))
      playScreens(app, clock)
      val lamps = for (x <- 0 until 480 by 2; pixel = app.pixel(x, 150) if !pixel.isBackground) yield pixel.radiance.r
      for (i <- 3 to 6) assert(lamps.exists(light => Math.abs(light / (100 * Math.pow(10, i * 0.5)) - 1) < 0.2), s"lamp $i of ${lamps.max}")
      assert(app.canvas.shown(0).info.format == VulkanSignal.Hdr10.format)
    }
  }
}
