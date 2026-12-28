package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{FlyingCamera, OrbitView}
import me.kright.prostor.tone.Screen
import me.kright.prostor.sky.{EarthSky, SkyClock}
import me.kright.prostor.vulkan.{VulkanSignal, VulkanValidation}
import me.kright.prostor.view.{DisplayArea, Displays, SeenPixel}
import me.kright.prostor.model.Placement
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.sound.{SoundStream, SoundWorld}
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.Arena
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

  cardTest("bell: it goes round to the right, and a pause holds it") { card =>
    val run = new HeadlessRun(60, dt = 0.05, script = (frame, input) => input.keys.set(GLFW_KEY_SPACE, isDown = frame == 41))
    Using.resource(exampleApp(card, run)) { app =>
      playBell(app, new SoundWorld)
      // 40 frames of 0.05 s, 60°
      val bell = app.scene.node("bell").places(0).pose.origin
      assert(bell.x < -3 && Math.abs(bell.x / bell.z + Math.sqrt(3)) < 1e-6)
    }
  }

  cardTest("siren: the car drives by to the right, and from its inside nothing of the road goes away") { card =>
    val run = new HeadlessRun(100, dt = 0.05, script = (frame, input) => input.keys.set(GLFW_KEY_C, isDown = frame == 98))
    Using.resource(exampleApp(card, run)) { app =>
      playSiren(app, new SoundWorld, SoundStream.open(MadeSounds.writeMusic()))
      val car = app.scene.node("car").places(0).pose.origin
      assert(Math.abs(car.x - (120 - 25 * 5)) < 1e-6)
    }
  }

  cardTest("headphones: the plane goes round to the right, and H takes the head away and gives it back") { card =>
    Using.resource(new AcousticWorld(AcousticQuality.Light, Ears.Headphones)) { acoustics =>
      var ears = Vector.empty[Ears]
      val run = new HeadlessRun(60, dt = 0.05, script = { (frame, input) =>
        input.keys.set(GLFW_KEY_H, isDown = frame == 20 || frame == 40)
        ears :+= acoustics.ears
      })
      Using.resource(exampleApp(card, run)) { app =>
        playHeadphones(app, new SoundWorld, acoustics)
        val plane = app.scene.node("plane").places(0).pose.origin
        assert(plane.x < -3 && plane.y == 1.7)
      }
      assert(ears.distinct.size == 2 && ears(10) == Ears.Headphones && ears(30) == Ears.Speakers && ears.last == Ears.Headphones)
    }
  }

  cardTest("walls: P goes on to the next place, W takes its walls away and gives them back, and the car goes behind the house") { card =>
    val run = new HeadlessRun(300, dt = 0.05, script = { (frame, input) =>
      input.keys.set(GLFW_KEY_P, isDown = frame == 3 || frame == 6 || frame == 9)
      input.keys.set(GLFW_KEY_W, isDown = frame == 250)
      input.keys.set(GLFW_KEY_L, isDown = frame == 20)
    })
    Using.resource(exampleApp(card, run)) { app =>
      val acoustics = app.scope(new AcousticWorld(AcousticQuality.Light, Ears.Speakers))
      playWalls(app, new SoundWorld, acoustics)
      assert(acoustics.lines.size == 0 && app.scene.node("house").places.size == 1)
    }
  }

  test("a recording of walls has the car behind the house, and a tail in the tunnel, only while the walls are there") {
    given Arena = Arena.ofAuto().nn
    val half = PlaceSounds.pass / 2
    def levels(place: PlaceToHear): Vector[Double] = {
      val heard = recordWalls(place, Ears.Speakers)
      Vector.tabulate(4)(i => heard.levelDb(half + i * PlaceSounds.pass + 0.3, half + i * PlaceSounds.pass + 0.5))
    }
    val (field, tunnel, house) = (levels(PlaceToHear.field), levels(PlaceToHear.tunnel), levels(PlaceToHear.house))
    info(Seq(field, tunnel, house).map(_.map(level => f"$level%.1f").mkString(" ")).mkString("; "))
    assert(Math.abs(field(0) - field(2)) < 0.5)
    assert(tunnel(0) > tunnel(1) + 3 && tunnel(2) > tunnel(3) + 3)
    assert(house(0) < house(1) - 3 && house(2) < house(3) - 3)
  }

  test("the plane of headphones is where its words say, all round and above") {
    val told = Iterator.range(0, 300).map(i => PlaneRound.words(PlaneRound.at(i * 0.1))).toVector.distinct
    assert(told.take(8) == Vector("ahead", "ahead, to the right", "to the right", "behind, to the right", "behind", "behind, to the left", "to the left", "ahead, to the left"))
    assert(told.drop(8) == Vector("ahead and above", "above you", "behind and above"))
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
