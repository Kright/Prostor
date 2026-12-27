package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator}
import me.kright.prostor.examples.street.CarWheel
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.Scene

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** The car of `examples/drift/roadster.glb`; the README beside it names its nodes. Its zero is on the ground in the middle of its wheels, its front along +z. */
object Roadster {
  val wheelRadius = 0.304
  val wheelBase = 2.31
  /** around the body, without the wheels */
  val box: Pga3dAABB = Pga3dAABB(Pga3dPoint(-0.87, 0.13, -2.0), Pga3dPoint(0.87, 1.2, 1.91))
  /** where the driver and the passenger are */
  val cabinBox: Pga3dAABB = Pga3dAABB(Pga3dPoint(-0.68, 0.2, -0.95), Pga3dPoint(0.68, 1.2, 0.5))
  val wheels: ArraySeq[CarWheel] = ArraySeq(
    CarWheel("wheel_fl", 0.7475, wheelBase / 2),
    CarWheel("wheel_fr", -0.7475, wheelBase / 2),
    CarWheel("wheel_rl", 0.7525, -wheelBase / 2),
    CarWheel("wheel_rr", -0.7525, -wheelBase / 2))

  /** the eyes of who sits on the left */
  val driver: Pga3dPoint = Pga3dPoint(0.343, 1.0, -0.516)

  /** as much as the front wheels turn */
  private val steeringRatio = 15.5

  /** what [[driver]] sees by, in a car that stands so */
  def seat(pose: Pga3dMotor, lean: BodyLean): Pga3dMotor = pose.geometric(Placement.turn(yaw = 0, pitch = -lean.forwards, bank = lean.clockwise)).geometric(Pga3dTranslator.addVector(driver.toVectorUnsafe))

  /** In the folder the program is started from, or in one above it.
   *
   * @return null if it is not there */
  def file(from: Path = Path.of("")): Path | Null = {
    val folders = Iterator.iterate[Path | Null](from.toAbsolutePath)(folder => folder.nn.getParent).takeWhile(_ != null)
    folders.map(_.nn.resolve("examples/drift/roadster.glb")).find(Files.exists(_)).orNull
  }

  /** @param steer  radians to the right
   * @param rolled radians the wheels have turned forwards
   * @param speed  m/s, for the dials
   * @param turns  of the engine in a minute */
  def show(scene: Scene, model: LoadedModel, pose: Pga3dMotor, steer: Double, rolled: Double, speed: Double, turns: Double, lean: BodyLean): Unit = {
    scene.move(model.root, pose)
    model.turn("sprung", forwards = lean.forwards, clockwise = lean.clockwise)
    for (wheel <- wheels) model.turn(wheel.name, yaw = if (wheel.isFront) steer else 0, forwards = rolled)
    // the brakes, which steer and do not roll
    for (hub <- hubs) model.turn(hub, yaw = steer)
    model.turn("steering_wheel", clockwise = steer * steeringRatio)
    model.turn("needle_speed", clockwise = Math.toRadians(1.25) * Math.min(speed * 3.6, 240))
    model.turn("needle_rpm", clockwise = Math.toRadians(0.03) * Math.min(turns, 8000))
  }

  private val hubs = ArraySeq("hub_fl", "hub_fr")
}
