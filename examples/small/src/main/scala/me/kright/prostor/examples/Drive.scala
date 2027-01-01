package me.kright.prostor.examples

import me.kright.gametools.pga3d.geom.Pga3dOBB
import me.kright.gametools.pga3d.physics.{Pga3dForque, Pga3dInertia, Pga3dPhysicsBody, Pga3dVelocity}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTransform, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.physics1d.{OdeSolverCache, OdeSolverEuler}
import me.kright.prostor.engine.*
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.*
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** A car in a real town: `sbt "drive prague"`, or from the longest straight piece of a street, `sbt 'drive prague "Čechův most"'`. W, S, A, D or a gamepad, R begins again.
 * An example of what the ground and the traffic of a [[Scenery]] are asked for, and not of physics. */
@main def drive(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options, script = (_, input) => input.keys.set(GLFW_KEY_W, isDown = true))
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("prague")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  val sky = new ScenerySky(region.middle, startHour = 15)
  Using.resource(Scenery.app("Drive", 1600, 900, run, sky.environment))(app => playDrive(app, region, sky, startOn(region, own.drop(1).headOption)))
}

def playDrive(app: ProstorApp, region: Region, sky: ScenerySky, start: Placement): Unit = {
  val scenery = new Scenery(app, region)
  val ground = scenery.ground
  ground.await(start.pose.origin.x, start.pose.origin.z, radius = 100)      // before the car stands on it
  val car = new SprungCar(ground)
  car.jump(start)
  val body = app.build("car")(SprungCar.model)
  val wrecks = ArrayBuffer.empty[Wreck]
  val physics = new FixedStep(1.0 / 240)
  val (eye, pad) = (new AppEye(app), app.input.pad)
  var behind = start.pose.axisZ

  while (app.nextFrame()) {
    sky.follow(eye, scenery)
    val gas = app.input.axis(GLFW_KEY_W, GLFW_KEY_S) + pad.trigger(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) - pad.trigger(GLFW_GAMEPAD_AXIS_LEFT_TRIGGER)
    val wheel = app.input.axis(GLFW_KEY_D, GLFW_KEY_A) + pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X)
    if (app.input.wasPressed(GLFW_KEY_R)) car.jump(start)
    // it goes into another cell of the ground: the car waits until that is read
    if (ground.isKnown(car.place.x, car.place.z, radius = 60)) physics.advance(app.dt) {
      car.step(Math.clamp(gas, -1.0, 1.0), Math.clamp(wheel, -1.0, 1.0), physics.step)
      wrecks.foreach(_.step(ground, physics.step))
    }

    val traffic = scenery.traffic
    if (traffic != null) {
      for (other <- traffic.near(car.place, radius = 3) if car.touches(other.place, other.length, other.width) && traffic.take(other)) {
        // they brake for one that stands: such a one was where the car has been put
        if (car.velocity.norm > 1) wrecks += new Wreck(app.load(other.model, other.place), other)
      }
      for (wreck <- wrecks) traffic.obstacle(wreck.place, wreck.velocity, wreck.car.length, wreck.car.width)
      traffic.obstacle(car.pose, car.velocity, SprungCar.length, SprungCar.width)                          // the others brake for it
    }
    for (wreck <- wrecks if car.touches(wreck.place, wreck.car.length, wreck.car.width) && wreck.velocity.norm < car.velocity.norm) {
      wreck.velocity = car.velocity * 0.9
      car.slowDown(0.8)
    }

    app.scene.move(body.root, car.pose)
    for (wheel <- SprungCar.wheels) body.turn(wheel.name, yaw = if (wheel.isFront) car.steer else 0, forwards = car.rolled)
    for (wreck <- wrecks) app.scene.move(wreck.model.root, wreck.place)
    behind = (behind + (car.pose.pose.axisZ - behind) * Math.min(1, 4 * app.dt)).normalizedByNorm
    val head = car.place + Pga3dVector(0, 1, 0)
    val back = Pga3dVector(-behind.x, 0.28, -behind.z).normalizedByNorm
    val free = Math.min(ground.hit(head, back, within = 7), 7) - 0.4                                       // the camera does not go through walls either
    val view = app.look(Placement.looking(head + back * free, head).pose)
    app.text.line(f"${car.velocity.norm * 3.6}%.0f km/h", y = 0.93)
    scenery.follow(view)
    app.draw(view)
  }
}

/** at the beginning of the longest straight piece of a street of this name, or of any wide one, on its right side, looking along it: on the highest of what lies there */
def startOn(region: Region, name: Option[String]): Placement = {
  val streets = region.cells.cells.take(36).flatMap(region.cell(_).streets).filter(street => street.kind.isForCars && !street.isTunnel)
  val named = name.fold(streets.filter(_.lanes >= 2))(name => streets.filter(_.name == name))
  require(named.nonEmpty, s"no street ${name.getOrElse("of two lanes")} for cars within 1.5 km of the middle")
  val pieces = for (street <- named; i <- 0 until street.line.points.size - 1; from = street.line.points(i) if region.cells.contains(RegionCell.at(from))) yield (street, from, street.line.points(i + 1))
  val (street, from, to) = pieces.maxBy((_, a, b) => (b - a).length)
  val way = (to - from) * (1 / (to - from).length)
  val at = from + way * 5 + way.right * (if (street.lanes >= 2) street.width / 4 else 0)
  Placement.at(at.x, 1e4, at.z, yaw = Math.atan2(-way.x, way.z))
}

/** @param x to the left, and z ahead of the middle of the car, metres */
final case class CarSpring(name: String, x: Double, z: Double) {
  def isFront: Boolean = z > 0
}

/** A box on four springs, whose tyres hold as much as they are pressed on. */
final class SprungCar(ground: RegionGround) {
  import SprungCar.*

  private val body = Pga3dPhysicsBody.motionless(Pga3dInertia.cube(mass, 0.9, 0.5, 2.1), Pga3dMotor.id)
  private val cache = OdeSolverCache()
  private val under = new RegionPoint
  var steer, rolled = 0.0

  def pose: Placement = Placement(body.motor)

  def place: Pga3dPoint = body.globalCenter

  def velocity: Pga3dVector = velocityAt(place)

  /** onto the highest floor that is not over the place */
  def jump(to: Placement): Unit = {
    val at = to.pose.origin
    val up = ground.floor(at.x, at.y, at.z) + 0.7 - at.y
    body.transform = Pga3dTransform(Pga3dTranslator.addVector(Pga3dVector(0, up, 0)).geometric(to.pose))
    slowDown(0)
  }

  def slowDown(share: Double): Unit = body.localB = body.localB * share

  /** @param gas   -1 to 1: against the way it goes it is the brake
   * @param wheel -1 to 1, to the right */
  def step(gas: Double, wheel: Double, dt: Double): Unit = {
    val speed = velocity.antiDotI(pose.pose.axisZ)
    steer += (wheel * 0.6 / (1 + Math.abs(speed) / 9) - steer) * Math.min(1, 7 * dt)
    rolled += speed / radius * dt
    OdeSolverEuler.step(body, dt, addForces = _ => {
      body.addGlobalForque(Pga3dForque.force(place, Pga3dVector(0, -9.81 * mass, 0) - velocity * (40 + 0.6 * velocity.norm)))
      wheels.foreach(press(_, gas, speed))
    }, cache)
    stopAtWalls()
  }

  private def press(wheel: CarSpring, gas: Double, speed: Double): Unit = {
    val hub = body.transform.sandwich(Pga3dPoint(wheel.x, hubHeight, wheel.z))
    ground.floorAt(hub.x, hub.y - radius, hub.z, under)
    val short = under.height + radius - hub.y
    if (short > 0 && under.normalY > 0.5) {
      val up = under.normal
      val slides = velocityAt(hub)
      val load = Math.clamp(short * 45_000 - slides.antiDotI(up) * 3500, 0.0, 14_000.0)
      val ahead = body.transform.sandwich(Placement.turn(if (wheel.isFront) steer else 0).sandwich(Pga3dVector(0, 0, 1)))
      val aside = Pga3dVector.crossRightHanded(up, ahead).normalizedByNorm
      val along = Pga3dVector.crossRightHanded(aside, up)
      val isBraking = gas * speed < -0.5
      val pull = if (isBraking) gas * 4000 else if (gas == 0) slides.antiDotI(along) * (if (Math.abs(speed) < 1) -9000 else -60) else if (wheel.isFront) 0 else gas * 3600
      val wanted = along * pull - aside * (slides.antiDotI(aside) * 9000)
      val held = wanted * Math.min(1, load / Math.max(wanted.norm, 1e-9))
      // over the hub and not where the tyre stands, or it turns over in each bend
      body.addGlobalForque(Pga3dForque.force(hub, up * load) + Pga3dForque.force(hub + up * 0.2, held))
    }
  }

  /** Two circles, at its nose and its tail: each goes out of what it is in, and what it had of speed into that is lost. */
  private def stopAtWalls(): Unit =
    for (end <- ArraySeq(1.25, -1.25)) {
      val at = body.transform.sandwich(Pga3dPoint(0, 0, end))
      val free = ground.push(at, radius = 0.95)
      if (free ne at) {
        body.transform = Pga3dTransform(Pga3dTranslator.addVector(free - at).geometric(body.motor))
        val out = (free - at).normalizedByNorm
        val into = Math.min(velocityAt(free).antiDotI(out), 0)
        body.localB = body.localB + body.inertia.invert(body.transform.reverseSandwich(Pga3dForque.force(free, out * (-0.5 * mass * into))))
      }
    }

  private def velocityAt(point: Pga3dPoint): Pga3dVector = Pga3dVelocity.pointLinearVelocity(point, body.transform.sandwich(body.localB))

  /** whether another box on the ground is where this one is */
  def touches(other: Placement, otherLength: Double, otherWidth: Double): Boolean = boxOf(pose, length, width).intersects(boxOf(other, otherLength, otherWidth))
}

object SprungCar {
  /** metres, and kilograms */
  val (length, width, mass) = (4.2, 1.8, 1300.0)
  private val (radius, hubHeight) = (0.34, -0.3)
  val wheels: ArraySeq[CarSpring] = ArraySeq(CarSpring("front left", 0.82, 1.35), CarSpring("front right", -0.82, 1.35), CarSpring("back left", 0.82, -1.3), CarSpring("back right", -0.82, -1.3))

  /** a metre up and down: the place of the others is on the ground and not in their middle */
  private def boxOf(place: Placement, length: Double, width: Double): Pga3dOBB = Pga3dOBB(place.pose, halfSize = Pga3dVector(width / 2, 1, length / 2))

  def model(using Arena): Model = {
    val (paint, glass, rubber) = (Material("paint", baseColor = LinearColor(0.6, 0.03, 0.02), roughness = 0.3), Material("glass", baseColor = LinearColor(0.02, 0.025, 0.03), roughness = 0.1), Material("rubber", baseColor = LinearColor(0.02, 0.02, 0.02)))
    val hull = ArraySeq(MeshPart(SolidMesh.box("hull", -0.8, -0.3, -2.1, 0.8, 0.35, 2.1), paint), MeshPart(SolidMesh.box("cabin", -0.75, 0.35, -1.7, 0.75, 0.85, 0.6), glass), MeshPart(SolidMesh.box("roof", -0.76, 0.85, -1.6, 0.76, 0.9, 0.45), paint))
    Model(Node("car", parts = hull, children = wheels.map(wheel => Node(wheel.name, Placement.at(wheel.x, hubHeight + 0.05, wheel.z), ArraySeq(MeshPart(SolidMesh.cylinder("tyre", radius, 0.22, sides = 20), rubber))))))
  }
}

/** A car that was one of the traffic: it slides until it stands, and the others go round it. */
final class Wreck(val model: LoadedModel, val car: TrafficCar) {
  var place: Placement = car.place
  var velocity: Pga3dVector = car.velocity

  def step(ground: RegionGround, dt: Double): Unit = if (velocity.norm > 0) {
    velocity = velocity * Math.max(0, 1 - 7 * dt / velocity.norm)
    val before = place.pose.origin
    val free = ground.push(before + velocity * dt, radius = car.width / 2)
    val down = ground.floor(free.x, free.y, free.z) - before.y
    place = Placement(Pga3dTranslator.addVector(Pga3dVector(free.x - before.x, down, free.z - before.z)).geometric(place.pose), place.scale)
  }
}
