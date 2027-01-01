package me.kright.prostor.osm

import scala.util.Random

/** Small places that are nowhere, for tests and first pictures: nothing in them is of OpenStreetMap. */
object InventedTowns {
  /** Junctions of all kinds between 0 and 500 m: of four, a T, a sharp Y, a ring, a one-way street, a dead end, a path that crosses, a bridge over a street. */
  def junctions: MapSketch = {
    val map = new MapSketch
    map.line("highway" -> "secondary", "lanes" -> "2", "name" -> "Long Street")((-80, 250), (120, 250), (200, 250), (250, 250), (380, 250), (580, 250))
    map.line("highway" -> "residential")((120, -80), (120, 120), (120, 180), (120, 250), (120, 400), (120, 580))
    map.line("highway" -> "residential", "oneway" -> "yes")((120, 120), (250, 120), (250, 250))
    map.line("highway" -> "tertiary")((250, 250), (300, 330), (330, 460), (330, 580))
    map.line("highway" -> "service")((300, 330), (420, 340))
    val ring = Vector((444.0, 110.0), (440.0, 120.0), (430.0, 124.0), (420.0, 120.0), (416.0, 110.0), (420.0, 100.0), (430.0, 96.0), (440.0, 100.0))
    map.ring("highway" -> "tertiary", "junction" -> "roundabout")(ring*)
    map.line("highway" -> "tertiary")(ring(2), (430, 180), (380, 250))
    map.line("highway" -> "residential")(ring(6), (430, -80))
    map.line("highway" -> "footway")((60, 180), (120, 180), (190, 190))
    map.spot(120, 180, "highway" -> "crossing")
    map.spot(120, 250, "highway" -> "traffic_signals")
    map.line("highway" -> "tertiary")((200, 580), (200, 440))
    map.line("highway" -> "tertiary", "bridge" -> "yes", "layer" -> "1")((200, 440), (200, 360))
    map.line("highway" -> "tertiary")((200, 360), (200, 250))
    map.line("highway" -> "service")((120, 400), (280, 400))
    map
  }

  /** A square kilometre around 0, 0: a grid of streets, houses along them, a river with two bridges, a park with a pond, a church of parts. */
  def town(seed: Int = 1): MapSketch = {
    val map = new MapSketch
    val random = new Random(seed)
    // from the north to the south between 60 and 120
    map.ring("natural" -> "water", "water" -> "river")((60, -700), (70, -200), (55, 100), (65, 700), (115, 700), (105, 100), (120, -200), (110, -700))
    val (xs, zs) = (Vector(-450.0, -300.0, -150.0, 0.0, 200.0, 350.0, 500.0), Vector(-450.0, -330.0, -210.0, -90.0, 30.0, 150.0, 270.0, 390.0))
    for (x <- xs) map.line("highway" -> (if (x == 0) "secondary" else "residential"))(zs.map(z => (x, z))*)
    for (z <- zs) {
      val kind = "highway" -> (if (z == 30) "secondary" else "residential")
      map.line(kind)(xs.filter(_ <= 0).map(x => (x, z))*)
      map.line(kind)(xs.filter(_ >= 200).map(x => (x, z))*)
      if (z == 30 || z == -330) map.line(kind, "bridge" -> "yes", "layer" -> "1")((0, z), (200, z))
    }
    for ((west, east) <- xs.zip(xs.tail) if west != 0; (north, south) <- zs.zip(zs.tail)) {
      if (west == -300 && north == -90) {
        map.box("leisure" -> "park", "name" -> "Old Park")(west + 10, north + 10, east - 10, south - 10)
        map.ring("natural" -> "water")((-250, -50), (-240, -20), (-210, -25), (-215, -55))
        for (_ <- 0 until 25) map.spot(west + 20 + random.nextInt(110), north + 72 + random.nextInt(36), "natural" -> "tree")
      } else if (west == -150 && north == 30) {
        map.box("building" -> "church", "height" -> "45", "name" -> "Church")(-100, 70, -60, 90)
        map.box("building:part" -> "yes", "height" -> "18", "roof:shape" -> "gabled", "roof:height" -> "8")(-90, 70, -60, 90)
        map.box("building:part" -> "yes", "height" -> "45", "roof:shape" -> "pyramidal", "roof:height" -> "18")(-100, 74, -90, 86)
      } else for (row <- Vector(north + 12, south - 24); at <- (west + 12).toInt to (east - 26).toInt by 16 if random.nextInt(8) > 0) {
        val levels = 2 + random.nextInt(4)
        val told = if (random.nextInt(3) == 0) Vector.empty else Vector("building:levels" -> levels.toString)
        map.box(("building" -> "yes") +: told*)(at, row, at + 14, row + 12)
      }
    }
    map
  }

  /** the coast goes from the south to the north through it, the sea in the east, with an island in it */
  def coast: MapSketch = {
    val map = new MapSketch
    // the land lies on the left of who goes along
    map.line("natural" -> "coastline")((250, 700), (220, 400), (300, 200), (250, -200))
    map.ring("natural" -> "coastline")((400, 200), (400, 260), (440, 260), (440, 200))
    map
  }
}
