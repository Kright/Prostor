package me.kright.prostor.examples.viewer

import me.kright.prostor.engine.*
import me.kright.prostor.view.Radiance
import me.kright.prostor.model.ModelException
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import scala.util.Using

/** not for the Steam Deck: it has one display */
class ViewerSuite extends ExampleTests {
  private lazy val carFile = TestCarFile.write(Path.of("target", "models", "car.gltf"))

  private def viewed(card: VulkanPhysicalDevice, displays: Int, script: (Long, FrameInput) => Unit = (_, _) => ())(check: ProstorApp => Unit): Unit = {
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    Using.resource(exampleApp(card, new HeadlessRun(30, script = script), sky)) { app =>
      playViewer(app, sky, carFile, displays)
      check(app)
    }
  }

  for (displays <- 1 to 3) cardTest(s"viewer: the whole model in the middle, on $displays of 3 displays") { card =>
    viewed(card, displays) { app =>
      val seen = for (x <- 2 until 480 by 8; y <- 2 until 270 by 8; pixel = app.pixel(x, y) if !pixel.isBackground) yield (x, y, pixel.radiance)
      assert(seen.exists((_, _, light) => isRed(light)) && seen.exists((_, _, light) => light.b > 3 * light.r), "the body and the wheel")
      assert(seen.forall((x, y, _) => x > 60 && x < 420 && y > 30 && y < 240) && seen.size > 30)
    }
  }

  cardTest("viewer: arrows turn the sun round the model") { card =>
    val lights = Seq(false, true).map { isTurned =>
      var light = Radiance(0, 0, 0)
      viewed(card, 1, (_, input) => input.keys.set(GLFW_KEY_DOWN, isTurned))(app => light = app.pixel(5, 200).radiance)
      light.g
    }
    assert(lights(1) < 0.8 * lights(0), "half a radian lower for a planet below")
  }

  cardTest("viewer: a click names what is under the mouse, on the picture; beside the model nothing") { card =>
    def shown(x: Int, y: Int): Seq[Byte] = {
      val file = Path.of("target", "pictures", s"viewer-$x-$y.png")
      def click(number: Long, input: FrameInput): Unit = {
        input.x = x
        input.y = y
        input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, number == 20)
      }
      Files.createDirectories(file.getParent)
      viewed(card, 1, click)(_.savePng(file))
      Files.readAllBytes(file).toSeq
    }

    val beside = shown(5, 5)
    assert(shown(180, 140) != beside && shown(5, 260) == beside)
  }

  cardTest("viewer: numpad 3 looks at the model from its side; `.` of the numpad comes to what was clicked, Home goes back to the whole of it") { card =>
    def seen(keys: Int*): Seq[Boolean] = {
      var model = Seq.empty[Boolean]
      def press(number: Long, input: FrameInput): Unit = {
        input.x = 180
        input.y = 140
        input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, number == 10)
        for ((key, i) <- keys.zipWithIndex) input.keys.set(key, number == 12 + 20 * i)
      }
      val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
      Using.resource(exampleApp(card, new HeadlessRun(60, script = press), sky)) { app =>
        playViewer(app, sky, carFile, 1)
        model = for (y <- 2 until 270 by 8; x <- 2 until 480 by 8) yield !app.pixel(x, y).isBackground
      }
      model
    }

    val (first, side, near, whole) = (seen(), seen(GLFW_KEY_KP_3), seen(GLFW_KEY_KP_DECIMAL), seen(GLFW_KEY_KP_DECIMAL, GLFW_KEY_HOME))
    assert(side != first && side.count(identity) > 30)
    assert(near != first && near.count(identity) > 1.2 * first.count(identity))
    assert(whole == first)
  }

  cardTest("viewer: with panels the axes are in the corner; a click on Y looks from above and is no click on the model") { card =>
    def seen(isClicked: Boolean): Seq[Boolean] = {
      val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
      // Y is up in the picture, four letters from both edges, and 2.6 above that at most
      def press(number: Long, input: FrameInput): Unit = {
        input.x = 480 - 4 * 13
        input.y = 4 * 13 - 2.6 * 13 * 0.95
        input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isClicked && number == 10)
      }
      Using.resource(new ProstorApp("test", 480, 270, new HeadlessRun(40, script = press), inspector = true, environment = sky, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
        playViewer(app, sky, carFile, 1)
        for (y <- 2 until 270 by 8; x <- 2 until 480 by 8) yield !app.pixel(x, y).isBackground
      }
    }

    val (first, above) = (seen(isClicked = false), seen(isClicked = true))
    assert(above != first && above.count(identity) > 30)
  }

  test("a file that is not there ends it with its path") {
    val instance = vulkan match {
      case instance: VulkanInstance if instance.devices.nonEmpty => instance
      case _ => cancel("no device")
    }
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    Using.resource(exampleApp(instance.devices(0), new HeadlessRun(3), sky)) { app =>
      assert(intercept[ModelException](playViewer(app, sky, Path.of("nothing.glb"), 1)).getMessage.nn.contains("nothing.glb: there is no file"))
    }
  }
}
