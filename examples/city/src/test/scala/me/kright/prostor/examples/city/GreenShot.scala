package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{AppEye, HeadlessRun}
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.GroundPoint
import me.kright.prostor.region.traffic.Traffic
import me.kright.prostor.scenery.{GreenLayer, LoopTime, Scenery, SceneryLayer, SceneryLife, ScenerySky, TrafficLayer}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** A picture from any place of a city, after its cars have driven for a while: `at=prague x=0 z=0 up=60 yaw=0 pitch=-30 hour=11 seconds=30 --headless 6 --png a.png`. Yaw as that of a compass.
 * `bare=1`: without what grows and moves. `see=cars` looks at where they are the closest, `see=tram` at a tram: from `far` metres at `yaw` and `pitch`. */
@main def greenShot(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word(1)).toMap
  def number(name: String, usual: Double): Double = words.get(name).fold(usual)(_.toDouble)
  val map = OsmRegion.open(Place.read(words.getOrElse("at", "prague"), size = 2000), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  val layers = SceneryLayer.usual(map).filterNot { case _: (GreenLayer | TrafficLayer) => words.contains("bare"); case _ => false }
  val sky = new ScenerySky(map.middle, number("hour", 11), cloudCover = number("clouds", 0.1))
  Using.resource(Scenery.app("Green", number("wide", 1600).toInt, 900, run, sky.earth)) { app =>
    app.settings = app.settings.copy(eye = app.settings.eye.copy(leastNits = 0.06))
    val eye = new AppEye(app)
    val scenery = new Scenery(app, map, layers)
    scenery.hour = sky.hour
    val traffic = scenery.traffic
    var (x, z) = (number("x", 0), number("z", 0))
    var up = number("up", 60)
    val (yaw, pitch) = (Math.toRadians(number("yaw", 0)), Math.toRadians(number("pitch", -30)))
    def look: CityEye = CityEye(Pga3dPoint(x, map.heights.bed(x, z) + up, z), yaw + Math.PI, pitch)
    var isFirst = true
    val tally = new FrameTally(app)
    val liveMs = ArrayBuffer[Double]()
    while (app.nextFrame() && liveMs.length < number("frames", 1e9)) {
      eye.follow()
      if (isFirst) {
        val view = app.look(look.pose)
        def live(dt: Double): Unit = for (case life: SceneryLife <- scenery.lives) life.follow(view, dt, sky.hour)
        live(0)
        if (words.contains("quiet") && traffic != null) traffic.isBusy = false
        for (_ <- 0 until (number("seconds", 0) * 20).toInt) live(0.05)
        val town = if (traffic == null) null else traffic.town
        val found = if (town == null) null else words.getOrElse("see", "") match {
          case "cars" => crowd(town.cars.traffic, 45)
          case "train" => crowd(town.trains.traffic, 0)
          case "tram" => crowd(town.trams.traffic, 0)
          case "people" => crowd(town.walkers.traffic, 25)
          case "boat" => {
            val sailing = town.boats.sailing
            val kind = words.get("boat")
            val first = sailing.isThere.indices.indexWhere(i => sailing.isThere(i) && kind.forall(_ == sailing.kinds(i).toString))
            if (first < 0) null else GroundPoint(sailing.x(first), sailing.z(first))
          }
          case _ => null
        }
        if (found != null) {
          val far = number("far", 45)
          x = found.x - Math.sin(yaw) * Math.cos(pitch) * far
          z = found.z + Math.cos(yaw) * Math.cos(pitch) * far
          up = -Math.sin(pitch) * far + 1
          println(s"see ${found.x} ${found.z}")
        }
      }
      isFirst = false
      if (words.contains("beside") && traffic != null && traffic.town != null) traffic.town.nn.isBeside = true
      val view = app.look(look.pose, fovY = number("fov", 0.8))
      val began = LoopTime.now
      scenery.follow(view)
      liveMs += (LoopTime.now - began).ms
      app.draw(view)
      val took = LoopTime.now - began
      tally.add(took)
      if (took.ms > 16) println(f"late: frame ${liveMs.length}: $took; what lives ${liveMs.last}%.1f ms")
    }
    // the last frame writes the picture
    println(s"told: card ${FrameTally.spread(tally.cardMs)}; loop ${FrameTally.spread(tally.loopMs)}; what lives ${FrameTally.spread(liveMs)}")
    println(app.counts.toString.linesIterator.take(number("lines", 2).toInt).mkString("told: ", "\ntold: ", ""))
  }
}


/** where the most of them are within so many metres */
private def crowd(traffic: Traffic, within: Double): GroundPoint = {
  val there = (0 until traffic.count).filter(traffic.way(_) >= 0).map(i => GroundPoint(traffic.x(i), traffic.z(i)))
  there.maxBy(at => if (within == 0) -at.length else there.count(other => (other - at).length < within).toDouble)
}
