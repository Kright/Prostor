package me.kright.prostor.scenery.green

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{Beam, Lamp, LampColor, PlacedLamp}
import me.kright.prostor.model.Placement
import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.traffic.{Traffic, TrafficNet}
import me.kright.prostor.scenery.{TrafficCar, TrafficCustom}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The cars of a [[Traffic]] in the scene of an app, with their lamps.
 *
 * @param count of them at most: as many as [[carsOnMetre]] tells drive around the eye */
final class DrivingCars(app: ProstorApp, net: TrafficNet, custom: TrafficCustom, val count: Int = 1500) extends AutoCloseable {
  import DrivingCars.*

  private val shapes: Array[CarShape] = Array.tabulate(count) { i =>
    val luck = Chance.of(i.toLong, "which driven")
    if (luck < 0.025) CarShape.Bus else if (luck < 0.055) CarShape.Lorry else if (Chance.of(i.toLong, "taxi") < custom.taxis) CarShape.Taxi else CarShape.standing(Chance.of(i.toLong, "shape"))
  }
  val traffic: Traffic = new Traffic(net, count, carsOnMetre, front = shapes.map(shape => shape.length / 2 - shape.axles.last), base = shapes.map(shape => shape.axles.last - shape.axles(0)), length = shapes.map(_.length), seed = 20, isOnRoad = true)
  traffic.hiddenFrom = 380
  traffic.seenTo = 750

  val herds: Herds = new Herds(app, ArraySeq.from(shapes.map(_.driven)), shadowsTo = 100, oftenTo = 180)
  private val paints: Array[Double] = Array.tabulate(count) { i =>
    val luck = Chance.of(i.toLong, "paint")
    if (shapes(i).isPublic) custom.buses((luck * custom.buses.length).toInt).scale else CarPaints.scaleOf((luck * CarPaints.colors.length).toInt)
  }
  private val shown = new ShownCars(count)
  /** cars that somebody has taken, until they leave the [[traffic]] too */
  private val taken = ArrayBuffer.empty[(number: Int, life: Int)]
  private var headlamps: Array[PlacedLamp] = Array.empty
  private val nearest = new Array[Int](headlampCount)
  private val distances = new Array[Double](headlampCount)

  /** before the first [[show]], when all [[herds]] are open */
  def openLamps(): Unit = headlamps = Array.tabulate(headlampCount) { i =>
    val lamp = app.lights.add(headlamp, Placement.at(0, -2000, 0))
    lamp.factor = 0
    lamp.mapScale = 0.5
    lamp.castsShadow = i < castingCount
    lamp
  }

  /** While the arrays of [[traffic]] belong to the loop.
   *
   * @param night from 0 to 1 */
  def show(eye: Pga3dPoint, night: Double): Unit = {
    for ((number, life) <- taken if traffic.lives(number) == life) traffic.take(number)
    taken.clear()
    shown.copy(traffic)
    herds.begin()
    var car = 0
    while (car < count) {
      if (traffic.way(car) < 0) herds.hide(car)
      else if (herds.isDue(car, eye, traffic.x(car), traffic.y(car), traffic.z(car))) herds.put(car, eye, placeOf(car))
      car += 1
    }
    light(eye, night)
  }

  /** those whose middle is not farther from a place than that and a half of their length */
  def near(place: Pga3dPoint, radius: Double): ArraySeq[TrafficCar] = {
    val found = ArraySeq.newBuilder[TrafficCar]
    var car = 0
    while (car < count) {
      if (shown.way(car) >= 0) {
        val (toX, toY, toZ) = ((shown.x(car) + shown.rearX(car)) / 2 - place.x, shown.y(car) - place.y, (shown.z(car) + shown.rearZ(car)) / 2 - place.z)
        val far = radius + shapes(car).length / 2
        if (toX * toX + toY * toY + toZ * toZ < far * far) found += carOf(car)
      }
      car += 1
    }
    found.result()
  }

  private def carOf(car: Int): TrafficCar = {
    val place = placeOf(car)
    TrafficCar(car, shown.lives(car), place, velocity = place.pose.axisZ * shown.speed(car), shapes(car).length, 2 * shapes(car).halfWidth, shapes(car).driven)
  }

  /** @return false if it has gone meanwhile */
  def take(car: TrafficCar): Boolean = {
    val isThere = shown.way(car.number) >= 0 && shown.lives(car.number) == car.life
    if (isThere) {
      shown.way(car.number) = -1
      herds.hide(car.number)
      taken += ((number = car.number, life = car.life))
    }
    isThere
  }

  private def placeOf(car: Int): Placement = {
    val base = traffic.base(car)
    val (wayX, wayZ) = ((shown.x(car) - shown.rearX(car)) / base, (shown.z(car) - shown.rearZ(car)) / base)
    val ahead = shapes(car).axles.last
    Placement.at(
      x = shown.x(car) - wayX * ahead,
      y = shown.y(car) - shown.slope(car) * ahead,
      z = shown.z(car) - wayZ * ahead,
      yaw = Math.atan2(-wayX, wayZ),
      scale = paints(car),
      pitch = Math.atan(shown.slope(car)))
  }

  private def light(eye: Pga3dPoint, night: Double): Unit = {
    java.util.Arrays.fill(distances, lampsTo)
    java.util.Arrays.fill(nearest, -1)
    var car = 0
    while (night > 0 && car < count) {
      if (traffic.way(car) >= 0) {
        val far = Math.abs(traffic.x(car) - eye.x) + Math.abs(traffic.y(car) - eye.y) + Math.abs(traffic.z(car) - eye.z)
        if (far < distances(headlampCount - 1)) {
          var i = headlampCount - 1
          while (i > 0 && distances(i - 1) > far) {
            distances(i) = distances(i - 1)
            nearest(i) = nearest(i - 1)
            i -= 1
          }
          distances(i) = far
          nearest(i) = car
        }
      }
      car += 1
    }
    var i = 0
    while (i < headlampCount) {
      val lamp = headlamps(i)
      val own = nearest(i)
      // the farthest come and go softly
      lamp.factor = if (own < 0) 0 else night * Math.clamp((distances(headlampCount - 1) - distances(i)) / 15, 0.0, 1.0)
      if (own >= 0) {
        val ahead = traffic.front(own) + 0.08
        lamp.place = Placement.at(traffic.x(own) + traffic.wayX(own) * ahead, traffic.y(own) + lampHeight + traffic.slope(own) * ahead, traffic.z(own) + traffic.wayZ(own) * ahead, yaw = traffic.yaw(own), pitch = Math.atan(traffic.slope(own)))
      }
      i += 1
    }
  }

  override def close(): Unit = {
    herds.close()
    headlamps.foreach(_.close())
  }
}


private object DrivingCars {
  /** of a lane of a wide street */
  private inline val carsOnMetre = 0.02
  private inline val headlampCount = 24
  /** of them the nearest: each has a map of shadows that is drawn anew in each frame */
  private inline val castingCount = 4
  /** metres to the farthest car that lights the street */
  private inline val lampsTo = 260.0
  /** metres over the street */
  private inline val lampHeight = 0.7
  /** lux on the street before the car, and candela farther ahead */
  private inline val lux = 2.5
  private inline val candela = 1200.0
  /** Both of a car, dipped: nothing over the horizon, and on a level street as much light at two metres as at ten. How bright its glass is from each side is in [[ThingMaterial]]. */
  private val headlamp = Lamp(Beam.window(dipped, left = 0.75, right = 0.75, bottom = 0.6, top = 0.02, columns = 64), LampColor.ofKelvin(4300), reach = 45)

  private def dipped(to: Pga3dVector): Double = {
    val down = -to.y
    if (down <= 0) 0 else {
      val aside = Math.atan2(to.x, to.z) / 0.33
      Math.min(candela * MathUtil.smoothStep(Math.min(down / 0.02, 1)), lux * lampHeight * lampHeight / (down * down * down)) * Math.exp(-aside * aside)
    }
  }
}
