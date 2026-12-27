package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.SeenPixel
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

class StreetCarSuite extends ExampleTests {
  cardTest("the street is seen through the windows of a car, from its seat and through two cars, darker by what the glass takes") { card =>
    Using.resource(exampleApp(card, new HeadlessRun(30))) { app =>
      buildStreet(app, period = 120)
      val cars = ArraySeq(20.0, 28.0).map(z => (car = app.build("car")(CarModel()), pose = Placement.at(0, 0, z).pose))

      def seen(eye: Pga3dPoint, y: Int, hasGlass: Boolean): SeenPixel = {
        assert(app.nextFrame())
        for ((car, pose) <- cars) {
          app.scene.move(car.root, pose)
          app.scene.show(car.node("windows").nn, hasGlass)
        }
        app.draw(app.look(Placement.at(eye.x, eye.y, eye.z).pose))
        app.pixel(240, y)
      }

      for ((eye, y, panes) <- ArraySeq((Pga3dPoint(0.36, 1.2, 19.85), 115, 1), (Pga3dPoint(0, 1.2, 15), 135, 4))) {
        val open = seen(eye, y, hasGlass = false)
        val closed = seen(eye, y, hasGlass = true)
        val share = closed.radiance.g / open.radiance.g
        info(f"$panes panes: $share%.2f")
        assert(open.isBackground || open.distance > 40)
        assert(share > Math.pow(0.7, panes) && share < Math.pow(0.7, panes) + 0.2)
      }
    }
  }

  cardTest("from the seat of a car nothing is brighter through its windows than without them") { card =>
    Using.resource(exampleApp(card, new HeadlessRun(30))) { app =>
      buildStreet(app, period = 120)
      val windows = app.build("car")(CarModel()).node("windows").nn

      def seen(hasGlass: Boolean): ArraySeq[Double] = {
        assert(app.nextFrame())
        app.scene.show(windows, hasGlass)
        app.draw(app.look(Placement.at(0.36, 1.2, -0.15).pose, fovY = 1.8))
        for (y <- ArraySeq.range(5, app.height, 15); x <- ArraySeq.range(5, app.width, 15)) yield app.pixel(x, y).radiance.g
      }

      val shares = seen(hasGlass = true).zip(seen(hasGlass = false)).map(_ / _)
      info(f"from ${shares.min}%.2f to ${shares.max}%.2f")
      assert(shares.max < 1.001 && shares.count(_ < 0.8) > shares.size / 4)
    }
  }

  test("the car keeps its speed and its lane, comes back to it, and the street repeats") {
    val car = new DrivenCar(period = 120)
    val input = new FrameInput
    val poses = mutable.ArrayBuffer[Pga3dMotor]()

    def drive(seconds: Double): Pga3dMotor = {
      for (_ <- 0 until (seconds * 240).round.toInt) {
        car.step(input, 1.0 / 240)
        poses += car.pose(1)
      }
      car.pose(1)
    }

    val straight = drive(5)
    assert((straight.origin - Pga3dMotor.id.origin - Pga3dVector(DrivenCar.lane, 0, 60)).norm < 1e-6)
    input.keys.set(GLFW_KEY_A, isDown = true)
    assert(drive(0.5).origin.x > DrivenCar.lane + 0.1, "to the left")
    input.keys.set(GLFW_KEY_A, isDown = false)
    val back = drive(8)
    assert(Math.abs(back.origin.x - DrivenCar.lane) < 0.05 && back.axisZ.z > 0.999)
    assert(poses.forall(pose => pose.origin.z >= 0 && pose.origin.z < 120))
    input.keys.set(GLFW_KEY_S, isDown = true)
    car.step(input, 0.1)
    assert(car.isBraking)
    drive(5)
    assert((drive(1).origin - car.pose(1).origin).norm < 1e-9 && !car.isBraking)
  }

  cardTest("the wheels of the car roll as far as it goes, the front ones turn with the steering, the others do not") { card =>
    Using.resource(exampleApp(card, new HeadlessRun(3))) { app =>
      val model = app.build("car")(CarModel())
      assert(app.nextFrame())
      val car = new DrivenCar(period = 1000)
      val input = new FrameInput

      def wheel(name: String): Pga3dMotor = {
        car.show(app.scene, model, 1)
        model.node(name).nn.places(0).pose
      }

      val before = wheel("wheel_rl")
      for (_ <- 0 until 10) car.step(input, 1.0 / 240)
      val angle = 12.0 * 10 / 240 / CarModel.wheelRadius
      val rolled = wheel("wheel_rl").axisY
      assert(Math.abs(before.axisY.antiDotI(rolled) - Math.cos(angle)) < 1e-9 && rolled.z > 0, "its top goes forwards")

      input.keys.set(GLFW_KEY_D, isDown = true)
      for (_ <- 0 until 60) car.step(input, 1.0 / 240)
      assert(wheel("wheel_fr").axisX.z > 0.3 && Math.abs(wheel("wheel_rr").axisX.z) < 1e-12, "to the right")
      app.draw(app.look(Pga3dMotor.id))
    }
  }
}
