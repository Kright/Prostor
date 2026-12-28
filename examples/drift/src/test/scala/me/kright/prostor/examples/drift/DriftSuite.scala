package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.engine.*
import me.kright.prostor.examples.sounds.{DemoSound, Gamepad, KeyList}
import me.kright.prostor.examples.town.Town
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.{ClearNoon, Radiance}
import me.kright.prostor.vulkan.VulkanValidation
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.sound.{SoundDevice, SoundWorld}
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

class DriftSuite extends ExampleTests {
  cardTest("drift: a car goes round by itself, its tyres smoke") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    val run = new HeadlessRun(240, script = { (frame, input) =>
      input.keys.set(GLFW_KEY_F3, isDown = frame == 200)
      input.keys.set(GLFW_KEY_C, isDown = frame == 210)
    })
    Using.resource(new ProstorApp("test", 480, 270, run, inspector = true, environment = smoke, types = Town.types, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      playDrift(app, smoke, Roadster.file().nn)
      assert(smoke.puffCount > 100)
      assert(app.report.contains("smoke/columns"))
      assert(app.scene.node("gears").children.filter(_.isSeen).map(_.name) == ArraySeq("gear_1"))
      val door = app.pixel(65, 219)
      assert(isRed(door.radiance) && door.distance < 2, "from the seat")
      assert(app.pixel(240, 80).distance > 10, "nothing before the eyes")
    }
  }

  cardTest("drift: the list of keys is there until F1, which brings it back, and the panels have F3") { card =>
    val script = (frame: Long, input: FrameInput) => input.keys.set(GLFW_KEY_F1, isDown = frame == 2 || frame == 4)
    Using.resource(new ProstorApp("test", 480, 270, new HeadlessRun(4, script = script), inspector = true, environment = ClearNoon(), card = sameAs(card), cache = null)) { app =>
      val list = new KeyList(app)
      val shown = for (keys <- ArraySeq(DriveKeys.keys, DriveKeys.keys, DriveKeys.pad, DriveKeys.pad)) yield {
        assert(app.nextFrame())
        list.draw(keys.first, keys.groups)
        app.draw(app.look(Pga3dMotor.id))
        list.isShown
      }
      assert(shown == ArraySeq(true, false, false, true) && app.inspecting.nn.panelsKey == GLFW_KEY_F3)
    }
  }

  cardTest("drift: the car is seen through its smoke, two seconds after the start too, when the camera comes into it") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    Using.resource(exampleApp(card, new HeadlessRun(120), smoke, Town.types)) { app =>
      playDrift(app, smoke, Roadster.file().nn)
      val car = for (x <- 0 until 480 by 4; y <- 0 until 270 by 4; pixel = app.pixel(x, y) if pixel.distance < 8 && pixel.radiance.r > 1.5 * pixel.radiance.b) yield pixel
      assert(car.size > 150)
    }
  }

  cardTest("drift: the car is heard, and Tab opens what is told of the sound over the drive") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    Using.Manager { use =>
      val app = use(new ProstorApp("test", 1280, 720, new HeadlessRun(120, script = (frame, input) => input.keys.set(GLFW_KEY_TAB, isDown = frame == 20)), inspector = true, environment = smoke, types = Town.types,
        validation = VulkanValidation.Core, card = sameAs(card), cache = null))
      val acoustics = use(new AcousticWorld(AcousticQuality.Light, Ears.Speakers))
      val sound = new DemoSound(new SoundWorld, acoustics)
      val device = use(new SoundDevice(sound.world, keepSeconds = 1, driver = "dummy"))
      playDrift(app, smoke, Roadster.file().nn, sound = sound)
      assert(app.input.needsPointer, "the mouse is let go")
      assert(device.last.peak > 0.001 && device.refusal == null)
    }.get
  }

  cardTest("drift: by a gamepad alone a player drives, opens the menu, in which the pad drives nothing, and leaves the program") { card =>
    val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
    val pad = new Gamepad
    var app: ProstorApp | Null = null
    val opened = 60
    // metres the car has gone, by frames
    val gone = ArraySeq.newBuilder[Double]
    // the cross goes down over the two rows of the sound to "drive on", and right of it is the way out
    val presses = ArraySeq(GLFW_GAMEPAD_BUTTON_START) ++ ArraySeq.fill(3)(GLFW_GAMEPAD_BUTTON_DPAD_DOWN) ++ ArraySeq(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_A)
    val script = (frame: Long, _: FrameInput) => {
      gone += (if (frame == 1) 0 else app.nn.scene.ballOf(app.nn.scene.node("roadster.glb")).nn.center.z)
      val press = (frame.toInt - opened) / 8
      val buttons = if (frame >= opened && press < presses.size && (frame - opened) % 8 < 4) 1 << presses(press) else 0
      pad.hold(buttons, Map(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER -> 1.0))
    }
    Using.Manager { use =>
      val made = use(new ProstorApp("test", 1280, 720, new HeadlessRun(400, script = script), inspector = true, environment = smoke, types = Town.types,
        validation = VulkanValidation.Core, card = sameAs(card), cache = null))
      app = made
      val sound = new DemoSound(new SoundWorld, use(new AcousticWorld(AcousticQuality.Light, Ears.Speakers)))
      playDrift(made, smoke, Roadster.file().nn, sound = sound, pad = pad)
      val ways = gone.result()
      val steps = ways.drop(2).zip(ways.drop(1)).map(_ - _)
      assert(ways.size < 200, "it has been left")
      assert(steps(opened - 5) > steps(opened - 25) + 0.01 && steps.last < steps(opened), "the trigger is held all the time")
    }.get
  }

  cardTest("drift: from the seat the arrows, or the cross of a gamepad, turn the left mirror, up to the sky and down to the ground") { card =>
    def seenIn(keys: Int*)(buttons: Int*): Radiance = {
      val smoke = new Smoke(new EarthSky(TestPlace.moscow.at(TestPlace.summerDay)))
      val run = new HeadlessRun(50, script = { (_, input) =>
        input.keys.set(GLFW_KEY_S, isDown = true)
        keys.foreach(input.keys.set(_, isDown = true))
      })
      Using.resource(exampleApp(card, run, smoke, Town.types)) { app =>
        val pad = new Gamepad
        pad.hold(buttons.map(1 << _).sum, Map.empty)
        playDrift(app, smoke, Roadster.file().nn, start = DriftView.seat, pad = pad)
        app.pixel(15, 150).radiance
      }
    }

    val (up, down) = (seenIn(GLFW_KEY_UP)(), seenIn(GLFW_KEY_DOWN)())
    assert(up.b > 1.3 * up.r && down.b < 1.2 * down.r, s"$up $down")
    val (left, right) = (seenIn(GLFW_KEY_LEFT)(), seenIn(GLFW_KEY_RIGHT)())
    assert(left != right)
    assert(seenIn()(GLFW_GAMEPAD_BUTTON_DPAD_UP) == up && seenIn()(GLFW_GAMEPAD_BUTTON_DPAD_LEFT) == left, "by the cross")
  }

  test("the tyres of the sliding car roll until they are asked for more than their grip") {
    def after(seconds: Double, keys: Int*): SlidingCar = {
      val car = new SlidingCar
      val input = new FrameInput
      input.keys.set(GLFW_KEY_W, isDown = true)
      for (_ <- 0 until 480) car.step(DriverControls.byKeys(input), 1.0 / 240)
      input.keys.set(GLFW_KEY_W, isDown = false)
      for (_ <- 0 until 120) car.step(DriverControls.byKeys(input), 1.0 / 240)
      keys.foreach(key => input.keys.set(key, isDown = true))
      for (_ <- 0 until (seconds * 240).toInt) car.step(DriverControls.byKeys(input), 1.0 / 240)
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
      for (_ <- 0 until (seconds * 240).toInt) car.step(DriverControls.byKeys(input), 1.0 / 240)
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
