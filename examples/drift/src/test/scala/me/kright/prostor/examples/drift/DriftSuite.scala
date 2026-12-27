package me.kright.prostor.examples.drift

import me.kright.prostor.engine.*
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.Radiance
import me.kright.prostor.vulkan.VulkanValidation
import me.kright.prostor.smoke.Smoke
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

class DriftSuite extends ExampleTests {
  cardTest("drift: a car goes round by itself, its tyres smoke") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    val run = new HeadlessRun(240, script = { (frame, input) =>
      input.keys.set(GLFW_KEY_F1, isDown = frame == 200)
      input.keys.set(GLFW_KEY_C, isDown = frame == 210)
    })
    Using.resource(new ProstorApp("test", 480, 270, run, inspector = true, environment = smoke, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      playDrift(app, smoke, Roadster.file().nn)
      assert(smoke.puffCount > 100)
      assert(app.report.contains("smoke/columns"))
      val door = app.pixel(65, 219)
      assert(isRed(door.radiance) && door.distance < 2, "from the seat")
      assert(app.pixel(240, 80).distance > 10, "nothing before the eyes")
    }
  }

  cardTest("drift: the car is seen through its smoke, two seconds after the start too, when the camera comes into it") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    Using.resource(exampleApp(card, new HeadlessRun(120), smoke)) { app =>
      playDrift(app, smoke, Roadster.file().nn)
      val car = for (x <- 0 until 480 by 4; y <- 0 until 270 by 4; pixel = app.pixel(x, y) if pixel.distance < 8 && pixel.radiance.r > 1.5 * pixel.radiance.b) yield pixel
      assert(car.size > 150)
    }
  }

  cardTest("drift: from the seat the arrows turn the left mirror, up to the sky and down to the ground") { card =>
    def seenIn(keys: Int*): Radiance = {
      val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
      val run = new HeadlessRun(50, script = { (_, input) =>
        input.keys.set(GLFW_KEY_S, isDown = true)
        keys.foreach(input.keys.set(_, isDown = true))
      })
      Using.resource(exampleApp(card, run, smoke)) { app =>
        playDrift(app, smoke, Roadster.file().nn, start = DriftView.seat)
        app.pixel(15, 150).radiance
      }
    }

    val (up, down) = (seenIn(GLFW_KEY_UP), seenIn(GLFW_KEY_DOWN))
    assert(up.b > 1.3 * up.r && down.b < 1.2 * down.r, s"$up $down")
    val (left, right) = (seenIn(GLFW_KEY_LEFT), seenIn(GLFW_KEY_RIGHT))
    assert(left != right)
  }

  test("the tyres of the sliding car roll until they are asked for more than their grip") {
    def after(seconds: Double, keys: Int*): SlidingCar = {
      val car = new SlidingCar
      val input = new FrameInput
      input.keys.set(GLFW_KEY_W, isDown = true)
      for (_ <- 0 until 480) car.step(input, 1.0 / 240)
      input.keys.set(GLFW_KEY_W, isDown = false)
      for (_ <- 0 until 120) car.step(input, 1.0 / 240)
      keys.foreach(key => input.keys.set(key, isDown = true))
      for (_ <- 0 until (seconds * 240).toInt) car.step(input, 1.0 / 240)
      car
    }

    val (front, rear) = (Roadster.wheels.head, Roadster.wheels.last)
    val rolling = after(0.1)
    assert(rolling.velocity.z > 5 && Math.abs(rolling.velocity.x) < 1e-9 && rolling.slideOf(front).norm < 0.5 && rolling.slideOf(rear).norm < 0.5)
    val spinning = after(0.1, GLFW_KEY_W)
    assert(spinning.slideOf(rear).z < -4 && spinning.slideOf(front).norm < 0.5, "the rubber goes backwards")
    val locked = after(0.1, GLFW_KEY_SPACE)
    assert((locked.slideOf(rear) - locked.velocity).norm < 0.1)
    assert(after(3, GLFW_KEY_S).velocity.z < 0, "it stops, then goes back")
    assert(after(0.5, GLFW_KEY_D).pose(1).axisZ.x < -0.1 && after(0.5, GLFW_KEY_A).pose(1).axisZ.x > 0.1, "x is to the left")
  }

  test("the front wheels go to the lock at a walk and against a slide, and at speed no farther than bends the way best") {
    val car = new SlidingCar
    val input = new FrameInput

    def hold(seconds: Double, keys: Int*): Double = {
      for (key <- Seq(GLFW_KEY_W, GLFW_KEY_A, GLFW_KEY_D, GLFW_KEY_SPACE)) input.keys.set(key, isDown = keys.contains(key))
      for (_ <- 0 until (seconds * 240).toInt) car.step(input, 1.0 / 240)
      car.steered
    }

    hold(0.1, GLFW_KEY_SPACE)
    assert(hold(1, GLFW_KEY_D) > 0.94 && hold(1, GLFW_KEY_A) < -0.94, "it stands")
    hold(0.5)
    hold(3, GLFW_KEY_W)
    val bent = hold(0.4, GLFW_KEY_D)
    assert(Math.abs(bent - 0.55) < 0.02, bent)
    hold(1, GLFW_KEY_D, GLFW_KEY_SPACE)
    assert(hold(0.6, GLFW_KEY_A) < -0.8, "the rear has come round to the left")
  }
}
