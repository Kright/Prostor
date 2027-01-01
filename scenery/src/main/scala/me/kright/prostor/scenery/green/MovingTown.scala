package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.region.traffic.{TrafficNets, TrafficObstacles}
import me.kright.prostor.scenery.TrafficCustom

import scala.collection.immutable.ArraySeq

/** Cars, trams, trains, people and boats around the eye. All but trains mind each other. Any thread makes it, the loop calls it. Where they go is reckoned beside the loop and shown a frame later.
 *
 * Their arrays belong to the reckoning while [[isReckoning]], else to the loop. */
final class MovingTown(app: ProstorApp, start: TrafficNets, custom: TrafficCustom) extends AutoCloseable {
  val cars: DrivingCars = new DrivingCars(app, start.streets, custom)
  val trams: Rakes = new Rakes(app, start.tracks, ArraySeq.fill(30)(RakeShape.tram), onMetre = 0.0009, apart = 220, hiddenFrom = 500, seenTo = 900, seed = 5,
    paints = ArraySeq.tabulate(30)(i => custom.trams(i % custom.trams.length)))
  val trains: Rakes = new Rakes(app, start.lines, ArraySeq.tabulate(20)(i => RakeShape.trains(i % RakeShape.trains.length)), onMetre = 0.0006, apart = 0, hiddenFrom = 900, seenTo = 1800, seed = 6)
  val walkers: Walkers = new Walkers(app, start.paths)
  val boats: Boats = new Boats(app, start.water, custom.boats)
  private val meetings = new Meetings(cars.traffic, trams, walkers.traffic)
  /** those that have lamps */
  val vehicles: Array[Herd] = cars.herds.all ++ trams.herds.all ++ trains.herds.all ++ boats.herds.all
  /** what is still to be put into the scene, a share a frame */
  private var opening: List[() => Unit] = (vehicles ++ walkers.herds).toList.flatMap(herd => List(() => herd.open(), () => herd.open())) :+ (() => cars.openLamps())

  /** false: each frame waits for it, so a run is the same each time */
  var isBeside: Boolean = !app.isAtOnce
  @volatile private var isReckoning = false
  @volatile private var failure: Throwable | Null = null
  /** for the reckoning: where the eye is, how much time has gone, and the streets if there are others */
  private var eye = Pga3dPoint(0, 0, 0)
  private var seconds = 0.0
  private var other: TrafficNets | Null = null
  /** for the next reckoning */
  private var next: TrafficNets | Null = null
  /** seconds since what is shown was reckoned */
  private var passed = 0.0
  private val reckoning: Runnable = () => {
    try reckon() catch { case error: Throwable => failure = error }
    isReckoning = false
  }

  /** What is in the way of all who drive and walk, told anew before each [[follow]]. */
  val obstacles: TrafficObstacles = new TrafficObstacles

  /** From now on they go about in these streets. */
  def moveTo(nets: TrafficNets): Unit = next = nets

  /** once a frame
   *
   * @param night from 0 to 1 */
  def follow(place: Pga3dPoint, dt: Double, night: Double): Unit = {
    passed += dt
    if (opening.nonEmpty) {
      val now = if (app.isAtOnce) opening.length else 1
      opening.take(now).foreach(_())
      opening = opening.drop(now)
    }
    else if (!isReckoning) {
      if (failure != null) throw new IllegalStateException("the traffic of the city has failed", failure)
      cars.show(place, night)
      trams.show(place)
      trains.show(place)
      walkers.show(place, seconds)
      boats.show(place)
      eye = place
      seconds = Math.min(passed, 0.1)
      passed = 0
      other = next
      next = null
      cars.traffic.obstacles.clear()
      cars.traffic.obstacles.addAll(obstacles)
      isReckoning = true
      if (!isBeside) reckoning.run() else app.executor.execute(reckoning)
    }
    obstacles.clear()
  }

  private def reckon(): Unit = {
    val nets = other
    if (nets != null) {
      cars.traffic.moveTo(nets.streets)
      trams.traffic.moveTo(nets.tracks)
      trains.traffic.moveTo(nets.lines)
      walkers.traffic.moveTo(nets.paths)
      boats.sailing.moveTo(nets.water)
      other = null
    }
    meetings.follow(eye, seconds)
    cars.traffic.follow(seconds, eye.x, eye.z)
    trams.follow(eye, seconds)
    trains.follow(eye, seconds)
    walkers.traffic.follow(seconds, eye.x, eye.z)
    boats.sailing.follow(eye, seconds)
  }

  /** what is still reckoned ends by itself and touches nothing of the scene */
  override def close(): Unit = {
    cars.close()
    trams.close()
    trains.close()
    walkers.close()
    boats.close()
  }
}
