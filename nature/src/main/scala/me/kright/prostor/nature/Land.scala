package me.kright.prostor.nature

import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.HeightMap

import scala.collection.immutable.ArraySeq

/** What the ground is, as a function of a place, without an end: whoever draws it, drives over it or plants a tree asks here, from any thread, and gets no garbage.
 *
 * @param wild   metres of height at x and z, without roads; the same for the same place, and asked by several threads at once
 * @param water  height of the sea
 * @param cover  0 to 1 at x and z, how much of the ground crowns are to hide; roads, water, cliffs and heights stay free by themselves
 * @param limits where one kind of ground ends and another begins
 * @param roads  a later one is levelled to those before it and lies on top of them
 * @param plots  pieces with a ground of their own, which lies over all of that */
final class Land(val wild: (Double, Double) => Double, val water: Double = Double.NegativeInfinity, val cover: (Double, Double) => Double = Lands.groves(seed = 5),
                 val limits: GroundLimits = GroundLimits(), roads: ArraySeq[Road] = ArraySeq.empty, val plots: ArraySeq[Plot] = ArraySeq.empty) {
  private val lines = new Array[RoadLine](roads.length)
  for (i <- roads.indices) lines(i) = new RoadLine(roads(i), (x, z) => heightOver(x, z, i), (x, z) => roadAt(x, z, i) >= 0, water)

  /** as they lie on it, in their order */
  val roadLines: ArraySeq[RoadLine] = ArraySeq.from(lines)

  /** of all roads, in their order */
  val bridges: ArraySeq[RoadBridge] = roadLines.flatMap(line => line.spans.indices.map(i => new RoadBridge(line.road.bridges(i), line, this, line.spans(i)._1, line.spans(i)._2)))

  /** the same land with more of them */
  def withRoads(more: Road*): Land = new Land(wild, water, cover, limits, roads ++ more, plots)

  /** The same land that leaves the ground there to the program: nothing of it is drawn inside of them. */
  def withPlots(more: Plot*): Land = new Land(wild, water, cover, limits, roads, plots ++ more)

  /** A line on it, which it is not changed by: for a fence over a meadow, a hedge, a pipe. As high as the land along it, evened by some metres; it goes over the roads. */
  def line(points: Array[Pga3dPoint], isClosed: Boolean = false): RoadLine =
    new RoadLine(Road.dirt(points, width = 0.1, isClosed = isClosed, bank = 1), height, (_, _) => false, Double.NegativeInfinity)

  /** of the ground: under a bridge that below it, [[floor]] is for who may be on one */
  def height(x: Double, z: Double): Double = {
    var i = plots.length - 1
    while (i >= 0) {
      val ofPlot = plots(i).height
      if (ofPlot != null && plots(i).fromBorder(x, z, within = 0) < 0) return ofPlot(x, z)
      i -= 1
    }
    heightAround(x, z)
  }

  /** As if there were no [[Plot]]: at its border the ground of a program begins at this height. */
  def heightAround(x: Double, z: Double): Double = heightOver(x, z, lines.length)

  /** Under somebody at `y`: the highest of the ground and the bridges that is not over `y + 0.5`. The half metre is for a wheel that has gone in. */
  def floor(x: Double, y: Double, z: Double): Double = {
    val number = bridgeUnder(x, y, z, Land.step)
    val ground = height(x, z)
    if (number < 0) ground else Math.max(ground, deckHeight(bridges(number), x, y, z))
  }

  /** [[at]] of the [[floor]]. */
  def floorAt(x: Double, y: Double, z: Double, to: LandPoint): Unit = {
    val number = bridgeUnder(x, y, z, Land.step)
    if (number < 0 || deckHeight(bridges(number), x, y, z) < height(x, z)) at(x, z, to) else {
      val line = bridges(number).line
      line.surfaceAt(x, z, bridges(number).placeUnder(x, y, z, Land.step), to)
      to.cover = 0
      to.fromPlot = Double.PositiveInfinity
      to.kind = if (line.road.isPaved) GroundKind.Asphalt else GroundKind.Dirt
    }
  }

  /** Out of the rails and piers of bridges, for who walks or drives: level, and no farther than needed. Who is on a deck stays on it, however fast.
   *
   * @param radius of the one who is pushed, metres */
  def push(place: Pga3dPoint, radius: Double = 0.3): Pga3dPoint = {
    var x = place.x
    var z = place.z
    val number = bridgeUnder(x, place.y, z, Land.step)
    if (number >= 0 && bridges(number).bridge.rail > 0) {
      val on = bridges(number)
      val at = on.placeUnder(x, place.y, z, Land.step)
      val piece = at.toInt
      val aside = on.line.toLeft(x, z, piece)
      if (place.y < on.line.roadHeight(piece, at - piece, aside) + on.bridge.rail + Land.overRail) {
        val least = Math.max(on.railAt - radius, 0)
        val back = Math.clamp(aside, -least, least) - aside
        x += back * on.line.leftX(piece)
        z += back * on.line.leftZ(piece)
      }
    }
    var i = 0
    while (i < bridges.length) {
      val piers = bridges(i).piers
      var k = 0
      while (k < piers.length) {
        val pier = piers(k)
        val byX = x - pier.foot.x
        val byZ = z - pier.foot.z
        val far = Math.sqrt(byX * byX + byZ * byZ)
        val least = radius + pier.radius
        if (far < least && place.y > pier.foot.y - 1 && place.y < pier.foot.y + pier.height) {
          x = pier.foot.x + (if (far > 1e-9) byX * least / far else least)
          z = pier.foot.z + (if (far > 1e-9) byZ * least / far else 0)
        }
        k += 1
      }
      i += 1
    }
    if (x == place.x && z == place.z) place else Pga3dPoint(x, place.y, z)
  }

  /** of the ground or the water, whichever is higher */
  def surface(x: Double, z: Double): Double = Math.max(height(x, z), water)

  /** all there is to know of a place, written into `to`; five times the price of [[height]] */
  def at(x: Double, z: Double, to: LandPoint): Unit = {
    val step = 0.25
    val height = this.height(x, z)
    val leanX = this.height(x - step, z) - this.height(x + step, z)
    val leanZ = this.height(x, z - step) - this.height(x, z + step)
    val share = 1 / Math.sqrt(leanX * leanX + leanZ * leanZ + 4 * step * step)
    to.height = height
    to.normalX = leanX * share
    to.normalY = 2 * step * share
    to.normalZ = leanZ * share

    val number = nearestRoad(x, z)
    to.fromRoad = if (number < 0) Double.PositiveInfinity else fromRoad(lines(number), x, z)
    to.fromPlot = fromPlot(x, z, within = GroundLimits.told)
    to.cover = limits.cover(cover(x, z), height, to.normalY, Math.min(Math.min(to.fromRoad, fromBridge(x, z)), to.fromPlot), water)
    val beside = limits.kind(height, to.normalY, to.cover, water)
    to.kind = if (to.fromRoad > 0 || beside == GroundKind.Snow) beside else if (lines(number).road.isPaved) GroundKind.Asphalt else GroundKind.Dirt
  }

  /** Metres from a point along a unit vector to the ground or to a bridge, from above or below; 0 from under the ground, infinity if it is not met `within` so many. What is thinner than some 0.2 % of the way there may be passed. */
  def hit(from: Pga3dPoint, way: Pga3dVector, within: Double): Double = {
    var least = within
    var i = 0
    while (i < bridges.length) {
      least = Math.min(least, bridges(i).hit(from, way, least))
      i += 1
    }
    val ground = hitGround(from, way, least)
    if (least < within) Math.min(ground, least) else ground
  }

  private def hitGround(from: Pga3dPoint, way: Pga3dVector, within: Double): Double = {
    def above(far: Double): Double = from.y + way.y * far - height(from.x + way.x * far, from.z + way.z * far)

    // as fast as the ground may come nearer, if it is no steeper than that
    val closing = Math.max(Land.steepest * Math.hypot(way.x, way.z) - way.y, 0.1)
    var over = above(0)
    if (over <= 0) return 0
    var far = 0.0
    while (far < within) {
      val before = far
      far = Math.min(far + Math.max(over / closing, Land.leastStep + 0.002 * far), within)
      over = above(far)
      if (over <= 0) return Bisection.search(before, far, tolerance = 0.001)(above(_) > 0)
    }
    Double.PositiveInfinity
  }

  /** the number of the road whose edge is the nearest, or that lies on top; -1 for none near */
  private[nature] def nearestRoad(x: Double, z: Double): Int = {
    var found = roadAt(x, z, lines.length)
    if (found < 0) {
      var least = Double.PositiveInfinity
      var i = 0
      while (i < lines.length) {
        val far = fromRoad(lines(i), x, z)
        if (far < least) {
          least = far
          found = i
        }
        i += 1
      }
    }
    found
  }

  /** the last of the first `count` roads that lies there, -1 for none */
  private def roadAt(x: Double, z: Double, count: Int): Int = {
    var i = count - 1
    while (i >= 0 && fromRoad(lines(i), x, z) > 0) i -= 1
    i
  }

  /** metres to the edge; under a bridge to the end of the road there */
  private[nature] def fromRoad(line: RoadLine, x: Double, z: Double): Double = {
    val place = line.nearestOnGround(x, z)
    if (place < 0) return Double.PositiveInfinity
    val fromSide = Math.abs(line.aside(x, z, place)) - line.road.width / 2
    val under = line.underBridge(place)
    if (under > 0) Math.max(fromSide, under) else fromSide
  }

  /** metres on the map to the side of the nearest bridge, below zero under it: no tree may grow through it */
  private[nature] def fromBridge(x: Double, z: Double): Double = {
    var least = Double.PositiveInfinity
    var i = 0
    while (i < bridges.length) {
      least = Math.min(least, bridges(i).fromSide(x, z, within = GroundLimits.told))
      i += 1
    }
    least
  }

  /** metres to the border of the nearest plot, as [[Plot.fromBorder]] */
  private[nature] def fromPlot(x: Double, z: Double, within: Double): Double = {
    var least = Double.PositiveInfinity
    var i = 0
    while (i < plots.length) {
      least = Math.min(least, plots(i).fromBorder(x, z, within))
      i += 1
    }
    least
  }

  /** [[heightAround]] for a picture whose cells are so many metres wide */
  private[nature] def drawnHeight(x: Double, z: Double, cell: Double): Double = {
    var height = heightAround(x, z)
    var i = 0
    while (i < bridges.length) {
      height = bridges(i).heldUnder(x, z, height, cell)
      i += 1
    }
    height
  }

  /** 0 to 1, how much of the sky bridges leave to a place on the ground */
  private[nature] def skyUnderBridges(x: Double, y: Double, z: Double): Double = {
    var left = 1.0
    var i = 0
    while (i < bridges.length) {
      left *= 1 - bridges(i).skyHidden(x, y, z)
      i += 1
    }
    left
  }

  /** the number of the bridge whose deck is the highest one that is not `up` metres over a point, -1 for none */
  private def bridgeUnder(x: Double, y: Double, z: Double, up: Double): Int = {
    var found = -1
    var highest = Double.NegativeInfinity
    var i = 0
    while (i < bridges.length) {
      val place = bridges(i).placeUnder(x, y, z, up)
      if (place >= 0) {
        val height = bridges(i).line.surface(x, z, place)
        if (height > highest) {
          highest = height
          found = i
        }
      }
      i += 1
    }
    found
  }

  private def deckHeight(bridge: RoadBridge, x: Double, y: Double, z: Double): Double = bridge.line.surface(x, z, bridge.placeUnder(x, y, z, Land.step))

  private def heightOver(x: Double, z: Double, count: Int): Double = {
    var height = wild(x, z)
    var i = 0
    while (i < count) {
      val line = lines(i)
      val place = line.nearestOnGround(x, z)
      if (place >= 0) height = line.levelled(x, z, place, height)
      i += 1
    }
    height
  }
}


object Land {
  /** the tangent of a slope that a ray expects at most: over a steeper one it is no slower, but may pass a thin crest */
  private inline val steepest = 1.5
  /** metres */
  private inline val leastStep = 0.1
  /** metres that a floor may be over who asks for it */
  private inline val step = 0.5
  /** metres over a rail up to which who is there is held back by it: a head, a car whose middle is told */
  private inline val overRail = 1.5

  /** The land of a grid, one of a file or of an editor. Beyond its edge it goes on level. */
  def of(hills: HeightMap, water: Double = Double.NegativeInfinity, cover: (Double, Double) => Double = Lands.groves(seed = 5), limits: GroundLimits = GroundLimits(),
         roads: ArraySeq[Road] = ArraySeq.empty, plots: ArraySeq[Plot] = ArraySeq.empty): Land = new Land(hills.height, water, cover, limits, roads, plots)
}
