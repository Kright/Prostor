package me.kright.prostor.examples.landscape

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{ExampleTests, HeadlessRun}
import me.kright.prostor.nature.Nature
import me.kright.prostor.sky.{EarthSky, SkyClock}
import org.lwjgl.glfw.GLFW.{GLFW_KEY_B, GLFW_KEY_W}

import scala.util.Using

class LandscapeSuite extends ExampleTests {
  cardTest("landscape: a flight ahead over the road, and one by itself that stays as high over the ground") { card =>
    val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10))
    val run = new HeadlessRun(frames = 30, script = (number, input) => input.keys.set(GLFW_KEY_W, isDown = number > 5))
    Using.resource(exampleApp(card, run, sky, Nature.types)) { app =>
      val camera = new FlyingCamera(Pga3dPoint(205, Island.land.height(205, 300) + 6, 300), yaw = -0.5 * Math.PI, speed = 20)
      playLandscape(app, sky, camera)
      assert(Math.abs(camera.position.x - 205) > 5 && Math.abs(camera.position.z - 300) < 1)
      val below = app.pixel(app.width / 2, app.height - 20).place.nn
      // a bush may stand there
      val over = below.y - Island.land.height(below.x, below.z)
      assert(over > -0.05 && over < 3 && app.scene.objectsTaken > 20_000, s"$over m over the ground")
    }

    Using.resource(exampleApp(card, new HeadlessRun(frames = 30), sky, Nature.types)) { app =>
      val camera = new FlyingCamera(Pga3dPoint(0, Island.land.surface(0, 600) + 60, 600))
      playLandscape(app, sky, camera, speed = 100)
      val eye = camera.position
      assert(Math.abs(eye.z - 650) < 5 && Math.abs(eye.y - Island.land.surface(eye.x, eye.z) - 60) < 0.01)
    }
  }

  cardTest("landscape: who flies down onto the bridge stands on it, who is below stays below, B goes on to the next view") { card =>
    val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 23))
    val on = Island.land.bridges(0)
    val deck = on.line.place(on.from + on.length / 2).pose.origin
    for ((up, over) <- Seq(2.0 -> 0.3, -6.0 -> -6.0)) {
      Using.resource(exampleApp(card, new HeadlessRun(frames = 30, script = (_, input) => if (up > 0) input.keys.set(GLFW_KEY_W, isDown = true)), sky, Nature.types)) { app =>
        val camera = new FlyingCamera(Pga3dPoint(deck.x, deck.y + up, deck.z), pitch = -0.5 * Math.PI, speed = 20)
        playLandscape(app, sky, camera)
        assert(Math.abs(camera.position.y - deck.y - over) < 0.15)
      }
    }
    Using.resource(exampleApp(card, new HeadlessRun(frames = 4, script = (number, input) => input.keys.set(GLFW_KEY_B, isDown = number == 2)), sky, Nature.types)) { app =>
      val camera = new FlyingCamera(deck)
      playLandscape(app, sky, camera)
      assert((camera.position - on.line.place(on.from + on.length + 25).pose.origin).norm < 3)
    }
  }
}
