package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.model.Placement
import me.kright.prostor.view.{DirectionalLight, Illuminance, PlainEnvironment, Radiance}

import scala.collection.mutable
import scala.util.Using

class GearWindowSuite extends ExampleTests {
  test("N until the driver asks the engine for something, then the gears up and down one by one, R on the way back, N when it has stopped, and none for a moment only") {
    val (car, gearbox) = (new SlidingCar, new Gearbox)
    val shown = mutable.ArrayBuffer[(gear: Char, seconds: Double)]()

    def hold(seconds: Int, asked: DriverControls): Unit = for (_ <- 0 until seconds * 60) {
      for (_ <- 0 until 4) car.step(asked, 1.0 / 240)
      gearbox.step(car.driven, car.throttle, 1.0 / 60)
      val gear = GearWindow.gearOf(car, gearbox, before = if (shown.isEmpty) ' ' else shown.last.gear)
      if (shown.isEmpty || shown.last.gear != gear) shown += ((gear, 0.0))
      shown(shown.size - 1) = (gear, shown.last.seconds + 1.0 / 60)
    }

    hold(2, DriverControls.none)
    hold(20, DriverControls.none.copy(throttle = 1))
    hold(8, DriverControls.none.copy(brake = 1))
    hold(3, DriverControls.none.copy(isLocked = true))
    val gears = shown.map(_.gear).mkString
    assert(gears == "N1234321RN", gears)
    assert(shown.forall(_.seconds > 0.4), shown.toString)
  }

  test("a car that slides with its rear wheels locked is in a gear, not in N") {
    val (car, gearbox) = (new SlidingCar, new Gearbox)
    for (i <- 0 until 600) {
      car.step(DriverControls.none.copy(throttle = if (i < 480) 1 else 0, isLocked = i >= 480), 1.0 / 240)
      gearbox.step(car.driven, car.throttle, 1.0 / 240)
    }
    assert(car.driven == 0 && GearWindow.gearOf(car, gearbox, before = '3').isDigit)
  }

  test("the pieces of all figures are convex, face the driver and lie within the height and the width") {
    for (gear <- GearWindow.gears; piece <- GearFigures.of(gear)) {
      for (i <- piece.indices) {
        val corner = piece((i + 1) % piece.size)
        val (before, after) = (corner - piece(i), piece((i + 2) % piece.size) - corner)
        assert(before.x * after.y - before.y * after.x > 0, s"$gear $piece")
      }
      for (corner <- piece) assert(corner.x > -0.01 && corner.x < GearFigures.width + 0.01 && corner.y > -0.01 && corner.y < 1.04, s"$gear $corner")
    }
  }

  cardTest("each gear is another figure in the window, as bright as the figures of the dial by day and by night") { card =>
    val window = Pga3dPoint(0.3155, 0.7877, 0.2451)
    val two = Pga3dPoint(0.384, 0.818, 0.24)
    for ((hour, light) <- Seq("day" -> 1000.0, "night" -> 0.0)) {
      val sky = Radiance(light, light, light)
      val environment = new PlainEnvironment(sky, sky, DirectionalLight(Pga3dVector(0, -1, 0), Illuminance(0, 0, 0)))
      Using.resource(exampleApp(card, new HeadlessRun(frames = 1 + GearWindow.gears.length), environment)) { app =>
        val car = app.load(Roadster.file().nn)
        val gear = new GearWindow(app.scene, car)

        def lit(at: Pga3dPoint, fovY: Double): Seq[Double] = {
          assert(app.nextFrame())
          app.draw(app.look(Placement.looking(Roadster.driver, at).pose, fovY))
          for (x <- 110 until 370 by 10; y <- 5 until 265 by 10) yield app.pixel(x, y).radiance.g
        }

        def ofFigure(lights: Seq[Double]): Double = {
          val bright = lights.filter(_ > lights.max / 2).sorted
          bright(bright.size / 2)
        }

        val ofDial = ofFigure(lit(two, fovY = 0.02))
        val pictures = for (letter <- GearWindow.gears) yield {
          gear.show(letter)
          val figure = lit(window, fovY = 0.03)
          val light = ofFigure(figure)
          assert(Math.abs(light / ofDial - 1) < 0.03, s"$letter by $hour: $light, and $ofDial on the dial")
          figure.map(_ > figure.max / 2)
        }
        for (picture <- pictures) assert(picture.count(identity) > 40 && picture.count(identity) < picture.size / 2, hour)
        assert(pictures.distinct.size == GearWindow.gears.length, hour)
      }
    }
  }
}
