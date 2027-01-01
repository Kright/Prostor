package me.kright.prostor.scenery

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoopWork
import me.kright.prostor.model.{CellRange, Placement}
import me.kright.prostor.region.traffic.{TrafficNetMaker, TrafficNets}
import me.kright.prostor.region.{GroundPoint, Region, RegionCell}
import me.kright.prostor.scene.SceneModel
import me.kright.prostor.scenery.green.{MovingTown, ThingNight}
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq

/** The [[MovingTown]] of a [[TrafficLayer]], in the streets around the eye. */
final class TrafficLife(app: ProstorApp, region: Region, isLeftHand: Boolean, custom: TrafficCustom) extends SceneryLife {
  /** false: nobody drives or walks */
  var isBusy: Boolean = true
  private val night = new ThingNight(app)
  private val maker = new TrafficNetMaker(region, isLeftHand, custom.boats)
  /** the nets that are being made */
  private var making: LoopWork[(nets: TrafficNets, town: MovingTown)] | Null = null
  private var cells: CellRange | Null = null
  private var moving: MovingTown | Null = null

  /** null until the streets around the eye are known */
  def town: MovingTown | Null = moving

  /** Cars that reach into so many metres around a place, as they are shown now; trams and trains are not among them. A question goes over all of them, some µs. */
  def near(place: Pga3dPoint, radius: Double): ArraySeq[TrafficCar] = {
    val town = moving
    if (town == null) ArraySeq.empty else town.cars.near(place, radius)
  }

  /** Something of the program that is in their way, told in each frame before the `follow` of the scenery: cars and trams brake, cars go round what stands if there is a lane beside theirs and it is free, people stop.
   *
   * @param place  of its middle on the ground, its length along z
   * @param length and `width` in metres */
  def obstacle(place: Placement, velocity: Pga3dVector, length: Double = 4.5, width: Double = 1.8): Unit = {
    val (town, at, way) = (moving, place.pose.origin, place.pose.axisZ)
    val level = Math.max(Math.hypot(way.x, way.z), 1e-6)
    if (town != null) town.obstacles.addLong(at.x, at.y, at.z, way.x / level, way.z / level, length, width, velocity.x, velocity.z)
  }

  /** From now on the car is the program's: it is not drawn, and another one comes elsewhere.
   *
   * @return false if it has gone already */
  def take(car: TrafficCar): Boolean = {
    val town = moving
    town != null && town.cars.take(car)
  }

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    night.follow(hour)
    if (isBusy) {
      followStreets(view.position)
      val town = moving
      if (town != null) {
        var i = 0
        while (i < town.vehicles.length) {
          tell(town.vehicles(i).nearModel)
          tell(town.vehicles(i).farModel)
          i += 1
        }
        town.follow(view.position, dt, night.share)
      }
    } else if (moving != null) moving.nn.obstacles.clear()
  }

  private def tell(model: SceneModel | Null): Unit = if (model != null) night.materials.tell(model)

  /** A large region has streets around the eye alone. They are made beside the loop. */
  private def followStreets(eye: Pga3dPoint): Unit = {
    if (making == null) {
      val wanted = maker.around(RegionCell.at(GroundPoint(eye.x, eye.z)))
      if (wanted != null && !isNear(wanted)) {
        val town = moving
        making = app.work("the streets for cars") { _ =>
          val nets = maker.make(wanted)
          (nets = nets, town = if (town == null) new MovingTown(app, nets, custom) else town)
        }
      }
    }
    val made = if (making == null) null else making.nn.result
    if (made != null) {
      making = null
      show(made.nets, made.town)
    }
  }

  /** whether the nets of now will do */
  private def isNear(wanted: CellRange): Boolean = {
    val now = cells
    now != null && Math.abs(wanted.firstX + wanted.lastX - now.firstX - now.lastX) <= 2 && Math.abs(wanted.firstZ + wanted.lastZ - now.firstZ - now.lastZ) <= 2
  }

  private def show(nets: TrafficNets, town: MovingTown): Unit = {
    cells = nets.cells
    if (moving == null) moving = town else town.moveTo(nets)
  }

  override def close(): Unit = {
    if (making != null) making.nn.close()
    if (moving != null) moving.nn.close()
  }
}
