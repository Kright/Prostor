package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.smoke.{Smoke, SmokeKind}

import scala.collection.immutable.ArraySeq

/** tyres that burn at two places of the lane of [[DrivenCar]], and that car, which goes through the smoke of them */
final class StreetSmoke(smoke: Smoke) {
  private val tyres = for (z <- ArraySeq(45.0, 100.0); aside <- ArraySeq(-0.7, 0.7)) yield
    (place = Pga3dPoint(DrivenCar.lane + aside, 0.05, z), smoke = smoke.source(SmokeKind.tyre))
  private val body = smoke.body(CarModel.box, CarModel.cabinBox)
  private var before = Pga3dPoint(0, 0, 0)

  def step(car: Pga3dMotor, dt: Double): Unit = {
    for (tyre <- tyres) tyre.smoke.emit(tyre.place, Pga3dVector(0, 0.4, 1.5), amount = 20)
    val way = car.origin - before
    before = car.origin
    // the road is a ring
    if (way.norm < 1) body.move(car, way / dt)
    smoke.advance(dt)
  }
}
