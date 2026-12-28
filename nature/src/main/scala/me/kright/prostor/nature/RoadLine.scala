package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Material, Model, Placement}
import me.kright.prostor.nature.road.{AlongRoad, RoadCurve, RoadProfile, SweptMesh}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A [[Road]] as it lies on a land. A place on it is a number: the point before it and the share of the way to the next one.
 *
 * @param below  height of the land with the roads before this one
 * @param isRoad whether one of those is there: this one is levelled to it */
final class RoadLine private[nature](val road: Road, below: (Double, Double) => Double, isRoad: (Double, Double) => Boolean, water: Double) {
  private val half = road.width / 2
  /** metres from the middle that are as high as the road */
  private[nature] val edge = half + RoadLine.shoulder
  /** numbers of the points of the road among [[points]]; a closed one has the first at its end again */
  private val passed = new ArrayBuffer[Int]
  /** some two metres from one to the next, less in a tight bend, on the ground of the road */
  val points: FlatArray[Pga3dPoint] = laid()
  /** of the segments: the last one of a closed road ends at the first point */
  private[nature] val count = if (road.isClosed) points.size else points.size - 1
  /** x and z of the beginning of each segment, and of the end: read from [[points]], [[nearest]] was three times slower once the JVM had compiled it for places far from the road */
  private[nature] val level: Array[Double] = Array.tabulate(2 * count + 2)(i => if (i % 2 == 0) points(i / 2 % points.size).x else points(i / 2 % points.size).z)
  /** along the line to each point, and to the end */
  private[nature] val metres: Array[Double] = {
    val sums = new Array[Double](count + 1)
    for (i <- 0 until count) sums(i + 1) = sums(i) + levelDistance(points(i), points(next(i)))
    sums
  }
  val length: Double = metres(count)
  /** x and z of a metre to the left at each point */
  private val leftsX, leftsZ = new Array[Double](count + 1)
  for (i <- 0 to count) {
    val before = if (road.isClosed) Math.floorMod(i - 1, count) else Math.max(i - 1, 0)
    val after = if (road.isClosed) i % count else Math.min(i, count - 1)
    val (dx, dz) = (level(2 * before + 2) - level(2 * before) + level(2 * after + 2) - level(2 * after), level(2 * before + 3) - level(2 * before + 1) + level(2 * after + 3) - level(2 * after + 1))
    leftsX(i) = dz / Math.hypot(dx, dz)
    leftsZ(i) = -dx / Math.hypot(dx, dz)
  }
  private val evening = new AlongRoad(metres, road.isClosed)
  /** 1 by the radius of the bend at each point, positive to the left */
  private[nature] val bends: Array[Double] = Array.tabulate(count + 1)(bendAt)

  /** numbers of the points at both ends of each bridge; on a closed road that begins on one the second is past the last point */
  private[nature] val spans: ArraySeq[(Int, Int)] = road.bridges.map(spanOf)
  /** of the segments: on a bridge */
  private val isDeck = new Array[Boolean](count)
  for ((first, last) <- spans; n <- first until last; i = n % count) {
    require(!isDeck(i), s"two bridges of one road at x ${level(2 * i)}, z ${level(2 * i + 1)}")
    isDeck(i) = true
  }
  /** metres to the nearer end of a bridge at each point, 0 on the ground */
  private val into = new Array[Double](count + 1)
  for ((first, last) <- spans; n <- first to last) put(into, n, Math.min(between(first, n), between(n, last)))

  /** where the road lies on an earlier one it is a part of that */
  private val isKept: Array[Boolean] = Array.tabulate(count + 1)(i => road.autoHeight && into(i) == 0 && isRoad(level(2 * i), level(2 * i + 1)))
  /** at each point of the middle, without a camber or ruts */
  private val heights: Array[Double] = if (road.autoHeight) ofLand() else {
    val profile = new RoadProfile(passed.map(metres(_)).toArray, Array.tabulate(passed.length)(i => road.points(i % road.points.length).y), road.isClosed)
    metres.map(profile.height)
  }
  /** metres that it rises for one ahead */
  private val grades: Array[Double] = Array.tabulate(count + 1) { i =>
    val before = if (road.isClosed) Math.floorMod(i - 1, count) else Math.max(i - 1, 0)
    val after = if (road.isClosed) i % count else Math.min(i, count - 1)
    (heights(before + 1) - heights(before) + heights(after + 1) - heights(after)) / (metres(before + 1) - metres(before) + metres(after + 1) - metres(after))
  }
  /** metres that it rises for one to the left */
  private val leans: Array[Double] = tilted()
  for (i <- 0 until points.size) points(i) = points(i).copy(y = heights(i))

  /** 0 to 1 at each point under a bridge, how far the ground has come down to its own; 0 where there is none */
  private val sunk: Array[Double] = sinking()
  /** metres of the widest bank at each point and near it */
  private val banks: Array[Double] = evening.around(Array.tabulate(count + 1)(i => (-1 to 1).map(side => bankOf((1 - sunk(i)) * overLand(i, side))).max), falling = 0.5)
  /** metres from the middle of the widest part that the land feels it, or that somebody asks for */
  private val widest = banks.map(reachOf).max
  private val firstColumn = column(least(_.x) - widest)
  private val firstRow = column(least(_.z) - widest)
  private val columns = column(-least(-_.x) + widest) - firstColumn + 1
  private val rows = column(-least(-_.z) + widest) - firstRow + 1
  /** numbers of the segments near a square of the world that the ground is levelled to: under a bridge only its banks */
  private val squares: Array[Array[Int]] = squaresOf(i => !isDeck(i) || sunk(i) < 1 || sunk(i + 1) < 1)
  /** and with all of the bridges */
  private val allSquares: Array[Array[Int]] = if (road.bridges.isEmpty) squares else squaresOf(_ => true)

  /** The place of the middle that is nearest on the map, on a bridge too, -1 if it is far away; told surely within 12 m of the edge. */
  def nearest(x: Double, z: Double): Double = nearestOf(nearSquare(x, z, allSquares), x, z)(_ => 0)

  /** The nearest one by the height too: where a road goes over itself, that of the two on which one is. */
  def nearest(at: Pga3dPoint): Double = nearestOf(nearSquare(at.x, at.z, allSquares), at.x, at.z)(place => this.at(heights, place) - at.y)

  /** the nearest one that is not over a bridge */
  private[nature] def nearestOnGround(x: Double, z: Double): Double = nearestOf(nearSquare(x, z, squares), x, z)(_ => 0)

  /** @param off metres of height to a place */
  private inline def nearestOf(near: Array[Int], x: Double, z: Double)(inline off: Double => Double): Double = {
    var best = Double.PositiveInfinity
    var found = -1.0
    var n = 0
    while (n < near.length) {
      val i = near(n)
      val fromX = level(2 * i)
      val fromZ = level(2 * i + 1)
      val dx = level(2 * i + 2) - fromX
      val dz = level(2 * i + 3) - fromZ
      val share = Math.clamp(((x - fromX) * dx + (z - fromZ) * dz) / (dx * dx + dz * dz), 0.0, 1.0)
      val acrossX = x - fromX - share * dx
      val acrossZ = z - fromZ - share * dz
      val up = off(i + share)
      val far = acrossX * acrossX + acrossZ * acrossZ + up * up
      if (far < best) {
        best = far
        // the end of a segment is the beginning of the next one, but for the last
        found = i + Math.min(share, RoadLine.beforeNext)
      }
      n += 1
    }
    found
  }

  /** metres from the middle at a place of [[nearest]], positive on the left of who goes along */
  def aside(x: Double, z: Double, place: Double): Double = {
    val i = place.toInt
    val share = place - i
    val fromX = level(2 * i)
    val fromZ = level(2 * i + 1)
    val dx = level(2 * i + 2) - fromX
    val dz = level(2 * i + 3) - fromZ
    val acrossX = x - fromX - share * dx
    val acrossZ = z - fromZ - share * dz
    Math.copySign(Math.sqrt(acrossX * acrossX + acrossZ * acrossZ), acrossX * dz - acrossZ * dx)
  }

  /** the height of the land at x and z, on the road, beside it or under a bridge
   *
   * @param place [[nearestOnGround]] to there
   * @param wild  the height without the road */
  private[nature] def levelled(x: Double, z: Double, place: Double, wild: Double): Double = {
    val far = Math.abs(aside(x, z, place))
    if (far <= edge) {
      val i = place.toInt
      underDeck(roadHeight(i, place - i, toLeft(x, z, i)), wild, i, place - i)
    }
    else beside(x, z, far, wild)
  }

  /** of its surface so many metres to the left of a segment, over a bridge too */
  private[nature] def roadHeight(i: Int, share: Double, aside: Double): Double = {
    val lean = Noise.mix(leans(i), leans(i + 1), share)
    // boards of a bridge have no ruts
    val worn = if (road.isPaved || !isDeck(i)) 1 else 1 - smoothStep(0, RoadLine.joint, Noise.mix(into(i), into(i + 1), share))
    Noise.mix(heights(i), heights(i + 1), share) + aside * lean + (if (worn > 0) worn * relief(Math.abs(aside), lean) else 0)
  }

  /** the height of the road at a place of it, over a bridge too */
  private[nature] def surface(x: Double, z: Double, place: Double): Double = roadHeight(place.toInt, place - place.toInt, toLeft(x, z, place.toInt))

  /** height, normal and the metres from the edge at a place of the road */
  private[nature] def surfaceAt(x: Double, z: Double, place: Double, to: LandPoint): Unit = {
    val i = place.toInt
    val aside = toLeft(x, z, i)
    val step = 0.25
    val lean = (roadHeight(i, place - i, aside + step) - roadHeight(i, place - i, aside - step)) / (2 * step)
    val climb = Noise.mix(grades(i), grades(i + 1), place - i)
    val share = 1 / Math.sqrt(1 + lean * lean + climb * climb)
    to.height = roadHeight(i, place - i, aside)
    to.normalX = -(lean * leftX(i) - climb * leftZ(i)) * share
    to.normalY = share
    to.normalZ = -(lean * leftZ(i) + climb * leftX(i)) * share
    to.fromRoad = Math.abs(aside) - half
  }

  /** x of a metre to the left of a segment */
  private[nature] def leftX(i: Int): Double = (level(2 * i + 3) - level(2 * i + 1)) / (metres(i + 1) - metres(i))

  private[nature] def leftZ(i: Int): Double = (level(2 * i) - level(2 * i + 2)) / (metres(i + 1) - metres(i))

  /** The ground at a piece of the road that is `height` high: that, or under a bridge what its bank has come down to, never as high as the deck. */
  private def underDeck(height: Double, wild: Double, i: Int, share: Double): Double =
    if (!isDeck(i)) height else {
      val under = height - RoadLine.underDeck * smoothStep(RoadLine.joint, RoadLine.joint + 0.1, Noise.mix(into(i), into(i + 1), share))
      Noise.mix(under, Math.min(wild, under), Noise.mix(sunk(i), sunk(i + 1), share))
    }

  /** Metres of a bank for a road so high over the land or so deep under it. */
  private def bankOf(over: Double): Double = Math.max(road.bank, RoadLine.bankOfMetre * Math.abs(over))

  /** The height beyond the edge. The bank goes down from the heights of all the line near by, each piece of it for the more the nearer its edge is, and for nothing where its own bank ends.
   * Two turns that are as near as one another count alike, so half way between them there is no step.
   *
   * @param far metres to the nearest piece */
  private def beside(x: Double, z: Double, far: Double, wild: Double): Double = {
    val near = nearSquare(x, z, squares)
    var sum, shares = 0.0
    var gone = 1.0
    // how far the banks under a bridge have come down, by the same shares: that of the nearest piece alone jumps inside a bend
    var sinks = 0.0
    var n = 0
    while (n < near.length) {
      val i = near(n)
      val fromX = level(2 * i)
      val fromZ = level(2 * i + 1)
      val dx = level(2 * i + 2) - fromX
      val dz = level(2 * i + 3) - fromZ
      val squared = dx * dx + dz * dz
      val along = Math.clamp(((x - fromX) * dx + (z - fromZ) * dz) / squared, 0.0, 1.0)
      val acrossX = x - fromX - along * dx
      val acrossZ = z - fromZ - along * dz
      val apart = acrossX * acrossX + acrossZ * acrossZ
      val bank = banks(i)
      if (apart < (edge + bank) * (edge + bank)) {
        val metres = Math.sqrt(squared)
        val fromEdge = Math.max(Math.sqrt(apart) - edge, 1e-6)
        val pull = (bank - fromEdge) / fromEdge
        val share = pull * pull * metres
        sum += share * underDeck(Noise.mix(heights(i), heights(i + 1), along) + Math.clamp(toLeft(x, z, i), -edge, edge) * Noise.mix(leans(i), leans(i + 1), along), wild, i, along)
        shares += share
        sinks += share * Noise.mix(sunk(i), sunk(i + 1), along)
        gone = Math.min(gone, fromEdge / bank)
      }
      n += 1
    }
    if (gone >= 1) wild else {
      // under a bridge, past the end of its bank, the wide banks of the road before it would meet in the middle of the valley
      val past = if (sinks == 0) 0 else smoothStep(0.3, 0.8, sinks / shares) * smoothStep(0, 3, far - edge)
      if (past >= 1) return wild
      val height = Noise.mix(sum / shares, wild, past)
      Noise.mix(height, wild, smoothStep(0, 1, Math.max(gone, (far - edge) / bankOf(height - wild))))
    }
  }

  /** metres to the left of a segment and of what goes on straight from it: beyond an end it is not [[aside]], which has another sign on the other side */
  private[nature] def toLeft(x: Double, z: Double, i: Int): Double = {
    val dx = level(2 * i + 2) - level(2 * i)
    val dz = level(2 * i + 3) - level(2 * i + 1)
    ((x - level(2 * i)) * dz - (z - level(2 * i + 1)) * dx) / Math.sqrt(dx * dx + dz * dz)
  }

  /** Metres from a place of [[nearestOnGround]] to the end of the road under a bridge, 0 on the road. Where the deck lies low over the ground it tells less: nothing grows there. */
  private[nature] def underBridge(place: Double): Double = {
    val i = place.toInt
    if (!isDeck(i)) 0 else {
      val share = place - i
      val far = Noise.mix(into(i), into(i + 1), share)
      val clear = Noise.mix(sunk(i) * overLand(i, 0), sunk(i + 1) * overLand(i + 1, 0), share) + RoadLine.underDeck
      val low = Math.min(far, Noise.mix(0.02, 0.25, smoothStep(RoadLine.joint, 2 * RoadLine.joint, far)))
      Noise.mix(low, far, smoothStep(0.8, 1.6, clear))
    }
  }

  def metresTo(place: Double): Double = {
    val i = place.toInt
    Noise.mix(metres(i), metres(i + 1), place - i)
  }

  /** The middle of the road so many metres from its beginning: for a bridge, a lantern, a start. */
  def point(along: Double): Pga3dPoint = {
    val place = placeAt(along)
    val i = Math.min(place.toInt, count - 1)
    Pga3dPoint(Noise.mix(level(2 * i), level(2 * i + 2), place - i), at(heights, place), Noise.mix(level(2 * i + 1), level(2 * i + 3), place - i))
  }

  /** metres up for one ahead, so many metres from its beginning: 0.05 is a climb of 5 % */
  def grade(along: Double): Double = at(grades, placeAt(along))

  /** metres of the bend there, positive to the left, infinity where it is straight */
  def radius(along: Double): Double = 1 / (at(bends, placeAt(along)) + 0.0)  // not below zero where it is straight

  /** radians by which it leans to a side there, positive where its left edge is the higher one */
  def tilt(along: Double): Double = Math.atan(at(leans, placeAt(along)))

  /** On the road or beside it, on the land there: looks ahead along the road and leans with it.
   *
   * @param aside metres from the middle, positive to the left */
  def place(along: Double, aside: Double = 0): Placement = {
    val at = groundAt(placeAt(along), aside)
    Placement.at(at.x, at.y, at.z, yaw = yawAt(along), pitch = Math.atan(grade(along)), bank = tilt(along))
  }

  /** Upright, for `app.build` and `app.load`: lanterns, posts, trees of an avenue.
   *
   * @param every metres; all around a closed road a little more or less, so that no gap is left
   * @param to    less than `from` on a closed road goes on over its beginning
   * @param yaw   from the way along the road, to the right: with π what stands on the right side looks back as what stands on the left looks ahead */
  def places(every: Double, aside: Double = 0, from: Double = 0, to: Double = length, yaw: Double = 0): FlatArray[Placement] = {
    require(every > 0, s"things $every m apart")
    val end = endOf(from, to)
    val isRound = road.isClosed && end - from >= length
    val count = if (isRound) Math.max(Math.round(length / every).toInt, 1) else ((end - from) / every + 1e-9).toInt + 1
    val step = if (isRound) length / count else every
    FlatArray.from(ArraySeq.tabulate(count) { i =>
      val along = around(from + i * step)
      val at = groundAt(placeAt(along), aside)
      Placement.at(at.x, at.y, at.z, yaw = yawAt(along) + yaw)
    })
  }

  /** An outline drawn along the line, closed at both ends: a rail, a kerb, a fence, a wall, a pipe; [[RoadOutline]] has some. Its uprights stay upright, its width leans with the road.
   * In pieces of 100 m; `v` of its uv are metres along it, `u` around it.
   *
   * @param to less than `from` on a closed road goes on over its beginning */
  def swept(name: String, material: Material, from: Double = 0, to: Double = length, aside: Double = 0)(outline: (Double, Double)*)(using Arena): Model = {
    val end = endOf(from, to)
    require(end > from, s"'$name' from $from m to $to m along a road")
    // that of the points of the line, on both rounds if it goes over the beginning, and its ends
    val between = metres.iterator.take(count) ++ metres.iterator.map(_ + length)
    val along = (Iterator(from) ++ between.filter(at => at > from + RoadLine.leastPiece && at < end - RoadLine.leastPiece) ++ Iterator(end)).toArray
    SweptMesh(name, material, along, ArraySeq.from(along).map { metres =>
      val place = placeAt(around(metres))
      val middle = groundAt(place, aside)
      val (leftX, leftZ) = leftOf(place)
      val lean = if (Math.abs(aside) <= edge) at(leans, place) else 0.0
      ArraySeq.from(outline).map((left, up) => Pga3dPoint(middle.x + left * leftX, middle.y + left * lean + up, middle.z + left * leftZ))
    })
  }

  private def endOf(from: Double, to: Double): Double = {
    require(from >= 0 && from <= length && to >= 0 && to <= length, s"from $from m to $to m of a road of $length m")
    if (road.isClosed && to < from) to + length else to
  }

  /** of a closed road that goes on over its beginning */
  private def around(along: Double): Double = if (road.isClosed && along > length) along - length else Math.min(along, length)

  /** on the road, or on the land beside it */
  private def groundAt(place: Double, aside: Double): Pga3dPoint = {
    val i = Math.min(place.toInt, count - 1)
    val (leftX, leftZ) = leftOf(place)
    val x = Noise.mix(level(2 * i), level(2 * i + 2), place - i) + aside * leftX
    val z = Noise.mix(level(2 * i + 1), level(2 * i + 3), place - i) + aside * leftZ
    val far = Math.abs(aside)
    val height = if (far <= edge) roadHeight(i, place - i, aside) else {
      // another turn may be nearer there
      val nearest = nearestOnGround(x, z)
      if (nearest < 0) below(x, z) else levelled(x, z, nearest, below(x, z))
    }
    Pga3dPoint(x, height, z)
  }

  /** x and z of a metre to the left, evened over the corners between segments */
  private def leftOf(place: Double): (Double, Double) = {
    val (x, z) = (at(leftsX, place), at(leftsZ, place))
    val far = Math.hypot(x, z)
    (x / far, z / far)
  }

  private def yawAt(along: Double): Double = {
    val (leftX, leftZ) = leftOf(placeAt(along))
    Placement.anglesOf(Pga3dVector(-leftZ, 0, leftX)).yaw
  }

  /** as [[nearest]] counts them, so many metres from the beginning */
  private def placeAt(along: Double): Double = {
    require(along >= 0 && along <= length, s"$along m along a road of $length m")
    var i = java.util.Arrays.binarySearch(metres, along)
    if (i < 0) i = -i - 2
    i = Math.min(i, count - 1)
    i + (along - metres(i)) / (metres(i + 1) - metres(i))
  }

  private def at(values: Array[Double], place: Double): Double = {
    val i = Math.min(place.toInt, count - 1)
    Noise.mix(values(i), values(i + 1), place - i)
  }

  /** a camber of asphalt, which goes as a tilt comes, ruts of wheels, the hollow of a path */
  private def relief(far: Double, lean: Double): Double = {
    val across = far / half
    if (road.isPaved) RoadLine.camber * Math.max(1 - across * across, 0) * (1 - smoothStep(0, 4 * RoadLine.camber / half, Math.abs(lean)))
    else if (road.hasLines) {
      val fromRut = (far - RoadLine.rut) / 0.22
      -0.05 * Math.exp(-fromRut * fromRut)
    }
    else -0.04 * Math.max(1 - across * across, 0)
  }

  /** metres from the middle that a piece with such a bank is known */
  private def reachOf(bank: Double): Double = half + Math.max(RoadLine.shoulder + bank, RoadLine.told)

  /** the numbers of the segments near each square, of those that are `taken` */
  private def squaresOf(taken: Int => Boolean): Array[Array[Int]] = {
    val lists = new Array[ArrayBuffer[Int] | Null](rows * columns)
    for (i <- 0 until count if taken(i)) {
      val (from, to) = (points(i), points(next(i)))
      val reach = reachOf(banks(i))
      for (row <- column(Math.min(from.z, to.z) - reach) - firstRow to column(Math.max(from.z, to.z) + reach) - firstRow;
           column <- column(Math.min(from.x, to.x) - reach) - firstColumn to column(Math.max(from.x, to.x) + reach) - firstColumn) {
        val square = row * columns + column
        if (lists(square) == null) lists(square) = new ArrayBuffer[Int]
        lists(square).nn += i
      }
    }
    lists.map(list => if (list == null) RoadLine.none else list.toArray)
  }

  private def nearSquare(x: Double, z: Double, squares: Array[Array[Int]]): Array[Int] = {
    val column = this.column(x) - firstColumn
    val row = this.column(z) - firstRow
    if (column < 0 || row < 0 || column >= columns || row >= rows) RoadLine.none else squares(row * columns + column)
  }

  private def next(i: Int): Int = if (i + 1 == points.size) 0 else i + 1

  private def column(metres: Double): Int = Math.floor(metres / RoadLine.square).toInt

  private def least(of: Pga3dPoint => Double): Double = (0 until points.size).map(i => of(points(i))).min

  private def levelDistance(from: Pga3dPoint, to: Pga3dPoint): Double = Math.hypot(to.x - from.x, to.z - from.z)

  /** through the places of all points; heights are still to come */
  private def laid(): FlatArray[Pga3dPoint] = {
    val curve = new RoadCurve(road.points, road.isClosed)
    val made = ArrayBuffer.empty[Pga3dPoint]
    for (i <- 0 until curve.spans) {
      val rough = Array.tabulate(17)(j => curve.at(i, j / 16.0))
      val metres = rough.indices.tail.map(j => levelDistance(rough(j - 1), rough(j))).sum
      val tightest = (1 until 16).map(j => RoadLine.radiusOf(rough(j - 1), rough(j), rough(j + 1)).abs).min
      val steps = Math.ceil(metres / Math.clamp(Math.sqrt(8 * RoadLine.offChord * tightest), 0.5, Math.clamp(road.bank, 1.0, 2.0))).toInt
      passed += made.length
      for (j <- 0 until steps) made += curve.at(i, j.toDouble / steps)
    }
    passed += made.length
    if (!road.isClosed) made += road.points.last.copy(y = 0)
    FlatArray.from(made)
  }

  private def bendAt(i: Int): Double = {
    // an end bends as the line does beside it
    val middle = if (road.isClosed) i else Math.clamp(i, 1, Math.max(count - 1, 1))
    if (count < 2) 0 else 1 / RoadLine.radiusOf(points(Math.floorMod(middle - 1, points.size)), points(middle % points.size), points((middle + 1) % points.size))
  }

  /** height of the land without this road so many metres to the left of a point of the line */
  private def belowBeside(i: Int, aside: Double): Double = below(level(2 * i) + aside * leftsX(i), level(2 * i + 1) + aside * leftsZ(i))

  /** as high as the land along it, evened */
  private def ofLand(): Array[Double] = {
    val land = Array.tabulate(count + 1)(i => Math.max(below(level(2 * i), level(2 * i + 1)), water + RoadLine.overWater))
    for ((first, last) <- spans) bridge(land, first, last)
    val near = 2 * road.bank
    val evened = (0 until 3).foldLeft(land)((heights, _) => evening.mean(heights, near))
    evening.joined(evened, fixed = Array.tabulate(count + 1)(i => if (isKept(i)) land(i) else Double.NaN), within = near)
  }

  /** straight from one end of a bridge to the other, or the valley under it would pull the road down */
  private def bridge(heights: Array[Double], first: Int, last: Int): Unit = {
    val (low, high) = (heights(first), heights(onLine(last)))
    for (n <- first to last) put(heights, n, Noise.mix(low, high, between(first, n) / between(first, last)))
  }

  private def spanOf(bridge: Bridge): (Int, Int) = {
    def nearestPoint(to: Pga3dPoint): Int = (0 until points.size).minBy(i => levelDistance(points(i), to))

    val (from, to) = (nearestPoint(bridge.from), nearestPoint(bridge.to))
    val (low, high) = (Math.min(from, to), Math.max(from, to))
    val span = if (road.isClosed && between(low, high) > length / 2) (high, low + count) else (low, high)
    require(span._2 - span._1 >= 2, s"$bridge begins and ends at one place of its road")
    span
  }

  /** the number of a point that may be past the last one of a closed road */
  private[nature] def onLine(n: Int): Int = if (n > count) n - count else n

  /** from one point of the line to a later one, whose numbers may be past the last */
  private def between(from: Int, to: Int): Double = metres(onLine(to)) + (if (to > count) length else 0) - metres(onLine(from)) - (if (from > count) length else 0)

  /** the first and the last point of a closed road are one */
  private def put(values: Array[Double], n: Int, value: Double): Unit = {
    values(onLine(n)) = value
    if (road.isClosed && onLine(n) % count == 0) {
      values(0) = value
      values(count) = value
    }
  }

  /** metres of the road over the land without it at a point of the line: in the middle, or at its left or right side */
  private def overLand(i: Int, side: Int): Double = heights(i) + side * edge * leans(i) - belowBeside(i, side * edge)

  /** At each end of a bridge the bank goes down under it, no steeper than earth lies. Where the land comes up to the deck it is held down there as at an end. */
  private def sinking(): Array[Double] = {
    val sunk = new Array[Double](count + 1)
    for ((first, last) <- spans) {
      val whole = between(first, last)

      def bankFrom(end: Int, step: Int): Double = {
        val some = Iterator.iterate(end)(_ + step).dropWhile(n => n > first && n < last && Math.abs(between(first, n) - between(first, end)) < RoadLine.leastBank || n == end).next()
        Math.max(RoadLine.underBankOfMetre * (-1 to 1).map(overLand(onLine(some), _)).max, RoadLine.leastBank)
      }

      val (ofFirst, ofLast) = (bankFrom(first, 1), bankFrom(last, -1))
      // of a short and high one the banks are steeper, for a point that is moved must not end a program
      val share = Math.min(RoadLine.ofBanks * whole / (ofFirst + ofLast), 1)
      val held = (first + 1 until last).filter(n => (-1 to 1).exists(overLand(onLine(n), _) < RoadLine.leastClear))
      for (n <- first to last) {
        val along = between(first, n)
        val byEnds = Math.min(smoothStep(0, share * ofFirst, along), smoothStep(0, share * ofLast, whole - along))
        put(sunk, n, held.foldLeft(byEnds)((least, other) => Math.min(least, smoothStep(0, RoadLine.leastBank, Math.abs(between(first, other) - along)))))
      }
    }
    sunk
  }

  private def tilted(): Array[Double] = {
    val own = road.tilt match {
      case RoadTilt.Level => new Array[Double](count + 1)
      case RoadTilt.ForSpeed(speed, most) =>
        val leans = bends.map(bend => -Math.tan(Math.clamp(Math.atan(speed * speed * bend / RoadLine.gravity), -most, most)))
        // nobody can lean the road at once: it comes within a second or two
        evening.mean(evening.mean(leans, speed / 2), speed / 2)
      case RoadTilt.OfPoints(angles) =>
        val leans = Array.tabulate(passed.length)(i => Math.tan(angles(i % angles.length)))
        val evened = new Array[Double](count + 1)
        for (span <- 0 until passed.length - 1; i <- passed(span) to passed(span + 1))
          evened(i) = Noise.mix(leans(span), leans(span + 1), smoothStep(metres(passed(span)), metres(passed(span + 1)), metres(i)))
        evened
    }
    evening.joined(own, fixed = Array.tabulate(count + 1) { i =>
      if (isKept(i)) (belowBeside(i, 1) - belowBeside(i, -1)) / 2 else Double.NaN
    }, within = RoadLine.leanedIn)
  }
}


object RoadLine {
  given CanEqual[RoadLine | Null, Null] = CanEqual.derived

  /** metres of level ground beside a road */
  private inline val shoulder = 0.7
  /** metres from the edge within which who asks for the distance gets it */
  private inline val told = 12.0
  /** from the middle to a rut, half of what is between the wheels of a car */
  private[nature] inline val rut = 0.8
  /** metres of a bank for one of height: no steeper than 1 to 2 on level land, for a smooth step is 1.5 times as steep in its middle, so turf holds on it */
  private inline val bankOfMetre = 3.0
  /** metres over the water at least */
  private inline val overWater = 1.6
  /** metres that the middle of asphalt is higher than its edges */
  private inline val camber = 0.06
  /** metres in which a road goes over into the plane of an earlier one */
  private inline val leanedIn = 20.0
  private inline val gravity = 9.81
  /** metres from the middle of a segment to the bend that it stands for */
  private inline val offChord = 0.02
  /** metres from one outline of what is swept to the next, at least */
  private inline val leastPiece = 0.05
  /** of the bank at the end of a bridge, which is steeper, 34 degrees: nobody looks at its turf */
  private inline val underBankOfMetre = 2.25
  /** metres of that bank at least */
  private inline val leastBank = 4.0
  /** the greatest share of a bridge that its two banks take */
  private inline val ofBanks = 0.7
  /** metres under a bridge from its end in which the ground is as high as the road: the cells of the ground have to come down behind the joint */
  private[nature] inline val joint = 0.6
  /** metres that the ground is lower than a deck at least */
  private[nature] inline val underDeck = 0.3
  /** metres of the deck over the land under which the land is held down */
  private inline val leastClear = 0.5
  /** metres, of a square of the world that has a list of segments */
  private inline val square = 48.0
  /** the greatest share of a segment: with the number of any segment before it, it is less than the next number */
  private[nature] inline val beforeNext = 1 - 1e-9
  private val none = new Array[Int](0)

  /** of the circle through three places on the map, positive if it bends to the left */
  private def radiusOf(before: Pga3dPoint, at: Pga3dPoint, after: Pga3dPoint): Double = {
    val (coming, going, all) = (at - before, after - at, after - before)
    Math.hypot(coming.x, coming.z) * Math.hypot(going.x, going.z) * Math.hypot(all.x, all.z) / (2 * (coming.z * going.x - coming.x * going.z))
  }
}
