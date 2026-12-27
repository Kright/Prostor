package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.{FrameInput, ProstorApp}
import me.kright.prostor.smoke.Smoke

import scala.collection.immutable.ArraySeq

/** The street at night, lit by its lanterns and by the lamps of two cars: one that is driven, and one that comes up from behind, stays there and goes
 * to the other lane beside it. If the environment is a [[Smoke]], tyres burn on the road ahead. */
final class LitStreet(app: ProstorApp) {
  private val period = 120.0
  Street.lamps(app.lights, buildStreet(app, period))
  private val cars = ArraySeq("car", "car behind").map(name => app.build(name)(CarModel()))
  private val lamps = cars.map(new CarLamps(app.lights, _))
  private val driven = new DrivenCar(period)
  private var seconds = 0.0

  private val smoke: Option[StreetSmoke] = app.environment match {
    case smoke: Smoke => Some(new StreetSmoke(smoke))
    case _ => None
  }

  def step(input: FrameInput, dt: Double): Unit = {
    seconds += dt
    driven.step(input, dt)
    smoke.foreach(_.step(car, dt))
  }

  /** before `app.draw` */
  def show(): Unit = {
    for ((car, lamps) <- cars.zip(lamps)) {
      driven.show(app.scene, car, share = 1)
      lamps.show(isDark = true, driven.isBraking)
    }
    app.scene.move(cars(1).root, Pga3dTranslator.addVector(behind).geometric(car))
  }

  def car: Pga3dMotor = driven.pose(share = 1)

  def seat: Pga3dMotor = driven.seat(share = 1)

  /** from one car to the other */
  private def behind: Pga3dVector = {
    val aside = CarBeams.smooth((seconds - 6) / 2)
    Pga3dVector(-2 * DrivenCar.lane * aside, 0, -(12 + 58 * (1 - CarBeams.smooth(seconds / 6)) - 4.5 * aside))
  }
}
