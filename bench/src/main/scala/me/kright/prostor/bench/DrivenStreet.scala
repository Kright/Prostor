package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dVector}
import me.kright.prostor.engine.{FixedStep, ProstorApp}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.{CarLamps, CarModel, DrivenCar, Street, buildStreet}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.MirrorFade
import me.kright.prostor.sky.EarthSky

import scala.collection.immutable.ArraySeq


/** the street of houses of the examples, with their car on it */
private final class DrivenStreet(app: ProstorApp) {
  private val period = 120.0
  private val lanterns = Street.lamps(app.lights, buildStreet(app, period))
  private val model: LoadedModel = app.build("car")(CarModel())
  private val lamps = new CarLamps(app.lights, model)
  app.lights.addPreciseBox(model.root, CarModel.cabinBox.expand(0.15))
  private val car = new DrivenCar(period)
  private val physics = new FixedStep(1.0 / 240)

  def drive(): Unit = {
    app.environment match {
      case sky: EarthSky => sky.advance(app.dt)
      case _ => ()
    }
    physics.advance(app.dt)(car.step(app.input, physics.step))
    car.show(app.scene, model, physics.share)
    val isDark = Street.isDark(app.environment)
    lamps.show(isDark, car.isBraking)
    lanterns.factor = if (isDark) 1 else 0
  }

  /** The left mirror reflects up and aside, that of the cabin aside, each more with time; their glasses stay in the housings. */
  def aimMirrors(): Unit = {
    val more = 0.1 + 0.02 * Math.sin(app.time)
    for ((name, towards) <- ArraySeq("mirror_left" -> Pga3dVector(more, more, 1), "mirror_cabin" -> Pga3dVector(-2 * more, 0, 1))) {
      app.scene.mirrors.turn(model.node(name).nn, Pga3dRotor.rotation(Pga3dVector(0, 0, 1), towards.normalizedByNorm))
    }
  }

  /** Cars of the same kind before it in its lane, ten metres from one to the next, that drive as it does: a call for each frame. Their mirrors are too small
   * for a picture, but for those of the first. */
  def leadRow(count: Int): () => Unit = {
    app.scene.mirrors.longestSide = 1024
    app.scene.mirrors.fade = MirrorFade(gone = 16, whole = 32)
    val ahead = ArraySeq.tabulate(count)(i => Placement.at(0, 0, 12.0 + 10 * i))
    val row = app.build("row", FlatArray.from(ahead))(CarModel())
    () => for (i <- ahead.indices) app.scene.move(row.root, i, car.pose(physics.share).geometric(ahead(i).pose))
  }

  /** a camera behind the car */
  def behind: Pga3dMotor = {
    val pose = car.pose(physics.share)
    val camera = new FlyingCamera(pose.origin - pose.axisZ * 5.5 - pose.axisX * 2.4 + Pga3dVector(0, 1.7, 0))
    camera.lookAt(pose.origin + pose.axisZ * 3 + Pga3dVector(0, 0.9, 0))
    camera.pose
  }

  /** a camera before it, on the pavement */
  def beside: Pga3dMotor = {
    val pose = car.pose(physics.share)
    val camera = new FlyingCamera(pose.origin + pose.axisZ * 4 + pose.axisX * 2.6 + Pga3dVector(0, 1.3, 0))
    camera.lookAt(pose.origin + Pga3dVector(0, 0.7, 0))
    camera.pose
  }

  /** the eyes of who drives it */
  def seat: Pga3dMotor = car.seat(physics.share)
}
