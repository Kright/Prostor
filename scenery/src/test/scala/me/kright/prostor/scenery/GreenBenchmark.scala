package me.kright.prostor.scenery

import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.DrivingSide
import me.kright.prostor.region.site.CellSite
import me.kright.prostor.region.traffic.{Traffic, TrafficNetBuilder}
import me.kright.prostor.scenery.green.{GreenPlan, TreePlanner}

/** What is told of a place that is on the disk already, and what it takes on one core: `sbt "scenery/Test/runMain me.kright.prostor.scenery.greenBenchmark prague"`. */
@main def greenBenchmark(names: String*): Unit =
  for (name <- names) {
    val map = OsmRegion.open(Place.read(name, size = 2000), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
    val isLeftHand = DrivingSide.isLeftAt(map.place.middle)
    val layer = new GreenLayer(isLeftHand)
    val plans = map.place.cells.cells.map(map.cell)
    for (_ <- 0 until 3; plan <- plans; detail <- CellDetail.values) layer.things(plan, detail)
    for (detail <- CellDetail.values) {
      val milliseconds = plans.map(plan => timeOf(layer.things(plan, detail)))
      println(f"$name%-10s $detail%-6s ms a cell: ${milliseconds.sum / plans.size}%.1f, the longest ${milliseconds.max}%.1f")
    }
    for (step <- Array(0.5, 2.0)) {
      val sites = plans.map(plan => new CellSite(plan, step))
      println(f"  squares of $step m: ${timeOf(plans.foreach(plan => new CellSite(plan, step))) / plans.size}%.1f ms, trees ${timeOf(sites.foreach(new TreePlanner(_, isDry = false, hasBushes = false))) / plans.size}%.1f")
    }
    val made = plans.map(new GreenPlan(_, isLeftHand))
    def count(name: String, of: GreenPlan => Int): Unit = println(f"  $name%-14s in a cell: ${made.map(of).sum / made.size}%6d, the most ${made.map(of).max}%6d")
    count("trees", _.trees.count(!_.tree.isBush))
    count("bushes", _.trees.count(_.tree.isBush))
    count("large things", _.streets.large.count)
    count("small things", _.streets.small.count)
    count("lamps", plan => plan.streets.lampCount)
    count("standing cars", _.cars.count)

    val builder = new TrafficNetBuilder(map.place.cells, map.heights, isLeftHand)
    val milliseconds = timeOf(plans.foreach(builder.add)) + timeOf(builder.result())
    val net = builder.result()
    println(f"  streets for cars: $milliseconds%.0f ms, ${net.ways} ways, ${net.kilometres}%.1f km of lanes, weight ${net.totalWeight}%.0f")
    for (count <- Array(1000, 5000)) {
      val traffic = new Traffic(net, count, onMetre = 1, front = Array.fill(count)(0.8), base = Array.fill(count)(2.6), length = Array.fill(count)(4.4), seed = 1)
      traffic.fill(0, 0)
      for (_ <- 0 until 1200) traffic.follow(1.0 / 60, 0, 0)
      val time = timeOf(for (_ <- 0 until 600) traffic.follow(1.0 / 60, 0, 0)) / 600
      val there = traffic.way.count(_ >= 0)
      println(f"  $count cars, $there there: $time%.3f ms a frame, mean speed ${traffic.speed.sum / there}%.1f m/s, standing ${traffic.speed.count(_ < 0.2)}, renewed ${traffic.lives.sum}")
    }
  }

private def timeOf(body: => Unit): Double = {
  val from = System.nanoTime()
  body
  (System.nanoTime() - from) * 1e-6
}
