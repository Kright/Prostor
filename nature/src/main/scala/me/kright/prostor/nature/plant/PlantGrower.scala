package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Uv}
import me.kright.prostor.nature.{PlantHabit, PlantKind}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** Grows a trunk, boughs and twigs with leaves. Every [[PlantDetail]] of one grower is the same plant.
 *
 * @param shape    a kind has as many as there are numbers
 * @param outlines of the pictures of twigs */
private[nature] final class PlantGrower(kind: PlantKind, shape: Int, outlines: ArraySeq[PlantOutline]) {
  import PlantGrower.*

  private val random = new Random(shape * 7919L + kind.name.hashCode)
  private val twigs = ArrayBuffer.empty[PlantTwig]
  private val fans = ArrayBuffer.empty[PlantFan]
  private val boughs = ArrayBuffer.empty[PlantBough]
  private var clumps = 0
  private val isStraight = kind.habit == PlantHabit.Spruce || kind.habit == PlantHabit.Pine
  private val lean = Pga3dVector(random.between(-0.04, 0.04), 0, random.between(-0.04, 0.04))
  private val bend = random.nextDouble() * 6
  /** the ends of what has a rounded crown are hidden in it */
  private val trunkHeight = kind.height * (kind.habit match {
    case PlantHabit.Broadleaf => 0.86
    case PlantHabit.Bush => 0.3
    case _ => 0.985
  })
  private val trunk = trunkRings.map(trunkAt)
  private val middle = Pga3dPoint(0, kind.height * (kind.crownFrom + 1) / 2, 0) + lean * (0.5 * kind.height)
  private val halfHeight = kind.height * (1 - kind.crownFrom) / 2

  kind.habit match {
    case PlantHabit.Spruce => growTiers()
    case PlantHabit.Bush => growStems()
    case _ => growBoughs()
  }

  /** @param height a share of that of the trunk, below 0 in the ground */
  private def trunkAt(height: Double): Pga3dPoint = {
    val wave = (if (isStraight) 0.008 else 0.028) * kind.height * Math.max(height, 0)
    Pga3dPoint(wave * Math.sin(4.1 * height + bend), trunkHeight * height, wave * Math.cos(5.3 * height + 2 * bend)) + lean * (trunkHeight * height * Math.max(height, 0))
  }

  private def trunkRadiusAt(height: Double): Double = kind.trunkRadius * (0.06 + 0.94 * Math.pow(1 - Math.clamp(height, 0.0, 1.0), if (isStraight) 0.8 else 0.7))

  private def growBoughs(): Unit = {
    val isPine = kind.habit == PlantHabit.Pine
    for (i <- 0 until kind.boughs) {
      val level = (i + 0.8 * random.nextDouble()) / kind.boughs
      val height = (kind.crownFrom + (0.98 - kind.crownFrom) * (if (isPine) level else 0.86 * level)) * kind.height / trunkHeight
      val root = trunkAt(Math.min(height, 1))
      val out = levelWay(i * golden + random.between(-0.35, 0.35))
      // branches and twigs go on beyond its end
      val long = 0.8 * kind.crownRadius * roundCrown(level) * random.between(0.78, 1.12)
      val rise = 2.4 * level * level * level + 0.4 * level + random.between(0.1, 0.5) - 0.5 * Math.max(kind.droop, 0)
      val way = (out + up * rise).normalizedByNorm
      // no higher than the plant is said to be, twigs too
      val length = Math.min(long / Math.max(Math.hypot(way.x, way.z), 0.7), Math.max((kind.height - 0.7 * kind.twig - root.y) / Math.max(way.y, 0.05), 0.5 * kind.twig))
      // it goes up first and hangs at its end
      val line = Array.tabulate(5) { k =>
        val t = k / 4.0
        root + way * (length * t) + direction() * (0.05 * length * t) + up * (length * (0.10 * Math.sin(Math.PI * t) - 0.38 * kind.droop * t * t))
      }
      boughs += new PlantBough(line, Math.min(trunkRadiusAt(height) * 0.62, 0.022 * length))
      growTwigs(line, way, long)
    }
    if (kind.habit != PlantHabit.Bare) for (i <- 0 until 10) {
      val root = trunkAt(1) + direction() * (0.25 * kind.twig) - up * (0.5 * kind.twig)
      addTwig(root, (up + direction() * 0.7).normalizedByNorm, size = kind.twig * random.between(0.8, 1.1), clump = trunkAt(1), rank = (i + 0.5) / 10)
    }
  }

  private def growStems(): Unit = {
    for (i <- 0 until kind.boughs) {
      val level = (i + 0.5) / kind.boughs
      val out = levelWay(i * golden + random.between(-0.3, 0.3))
      val way = (out * (0.25 + 1.0 * level) + up * random.between(0.75, 1.15)).normalizedByNorm
      val length = Math.min(kind.height * 0.68 / way.y, kind.crownRadius * 0.75 / Math.max(Math.hypot(way.x, way.z), 0.2)) * random.between(0.75, 1.0)
      val line = Array.tabulate(5) { k =>
        val t = k / 4.0
        Pga3dPoint(0, -0.1, 0) + out * (0.06 * kind.crownRadius) + way * (length * t) + direction() * (0.05 * length * t) - up * (0.12 * length * t * t)
      }
      boughs += new PlantBough(line, 0.4 * kind.trunkRadius)
      growTwigs(line, way, length)
    }
  }

  /** boughs aside of one, with leaves on them */
  private def growTwigs(line: Array[Pga3dPoint], way: Pga3dVector, long: Double): Unit = {
    val (branches, leaves) = kind.habit match {
      case PlantHabit.Bush => (4, 7)
      case PlantHabit.Pine => (6, 9)
      case PlantHabit.Bare => (5, 2)
      case _ => (6, 15)
    }
    val aside = levelAcross(way)
    for (k <- 0 until branches) {
      val t = 0.34 + 0.66 * k / (branches - 1.0)
      val from = along(line, t)
      val branchWay = (way * 0.7 + aside * ((if (k % 2 == 0) 1 else -1) * (if (k == branches - 1) 0.1 else random.between(0.55, 1.1))) + up * random.between(-0.25, 0.7 - 0.5 * kind.droop)).normalizedByNorm
      val branchLong = long * random.between(0.26, 0.44)
      val end = from + branchWay * branchLong
      if (k < branches - 1) boughs += new PlantBough(Array(from, from + branchWay * (0.5 * branchLong) + direction() * (0.06 * branchLong), end), 0.009 * long)
      val clump = from + branchWay * (0.6 * branchLong)
      // a clump of a bare tree is two twigs: one clump gives more of them than the next
      val first = if (kind.habit == PlantHabit.Bare) (clumps % 3 + 0.5) / 3 else 0.5
      clumps += 1
      for (i <- 0 until leaves) {
        val root = from + branchWay * (branchLong * random.between(0.05, 0.95)) + direction() * (0.12 * kind.twig)
        val hang = up * (if (kind.habit == PlantHabit.Pine) 0.6 else 0.25 - 0.9 * kind.droop)
        addTwig(root, (branchWay * 0.6 + direction() * 0.85 + hang).normalizedByNorm, size = kind.twig * random.between(0.75, 1.15), clump, rank = (i + first) / leaves)
      }
    }
  }

  private def growTiers(): Unit = {
    for (i <- 0 until kind.boughs) {
      // tiers: gaps between them are what a spruce is known by from afar
      val even = (i + 0.5) / kind.boughs
      val tier = Math.floor(even * tiers)
      val level = Math.clamp((tier + 0.5 * (even * tiers - tier) + random.between(-0.12, 0.12)) / tiers, 0.0, 0.98)
      val root = trunkAt(kind.crownFrom + (0.985 - kind.crownFrom) * level)
      val out = levelWay(i * golden + random.between(-0.3, 0.3))
      val long = kind.crownRadius * (0.05 + 0.95 * Math.pow(1 - level, 0.9) * Math.min(1, 0.7 + 3 * level)) * random.between(0.78, 1.1)
      // young ones rise, old ones hang and turn up at the tip
      val rise = kind.droop * (0.75 * level - 0.42 * (1 - level)) + random.between(-0.06, 0.06)
      val side = levelAcross(out)

      def at(t: Double): Pga3dPoint = root + out * (long * t * (1 - 0.12 * t)) + up * (long * (rise * t - 0.10 * Math.sin(Math.PI * t) + 0.12 * t * t * t))

      fans += new PlantFan(at, side, half = 0.40 * long + 0.10, random.nextInt(2), tint(), rank = 0.25 + 0.5 * (i % 2))
    }
    for (i <- 0 until 3) {
      val side = levelWay(i * Math.PI / 3)
      twigs += new PlantTwig(trunkAt(0.93), up, side, size = 0.075 * kind.height, picture = 0, clump = trunkAt(0.8), tint(), rank = 0)
    }
  }

  private def addTwig(root: Pga3dPoint, way: Pga3dVector, size: Double, clump: Pga3dPoint, rank: Double): Unit = {
    val level = levelAcross(way)
    val rise = Pga3dVector.crossRightHanded(level, way)
    // leaves lie rather level, for the light
    val roll = 0.65 * random.nextGaussian()
    twigs += new PlantTwig(root, way, level * Math.cos(roll) + rise * Math.sin(roll), size, random.nextInt(2), clump, tint(), rank)
  }

  private def tint(): LinearColor = {
    val light = random.between(0.86, 1.08)
    val yellow = random.between(-0.07, 0.07)
    LinearColor(light * (0.92 + yellow), 0.92 * light, light * (0.92 - yellow))
  }

  /** radius of a rounded crown by the height in it, 0 to 1 of the widest */
  private def roundCrown(level: Double): Double = Math.sqrt(Math.max(1 - Math.pow(1.7 * level - 0.68, 2), 0.07))

  private def levelWay(turn: Double): Pga3dVector = Pga3dVector(Math.cos(turn), 0, Math.sin(turn))

  private def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

  /** @param next what this version has gone over into where the next one is shown: each corner knows its place then */
  def mesh(detail: PlantDetail, next: PlantDetail): PlantMesh = {
    val to = new PlantMesh
    addTrunk(to, detail, next)
    for (bough <- boughs if bough.radius > detail.leastBough) addBough(to, bough, detail, next)
    val ranks = if (fans.isEmpty) twigs.map(_.rank) else fans.map(_.rank)
    val (growth, nextGrowth) = (growthOf(ranks, detail), growthOf(ranks, next))

    def nextOf(rank: Double): Double = if (rank < next.share) nextGrowth else 0

    // the tip of a spruce is always there
    if (fans.nonEmpty) twigs.foreach(twig => addCard(to, twig, twig.size, twig.size))
    else for (twig <- twigs if twig.rank < detail.share) addCard(to, twig, twig.size * growth, twig.size * nextOf(twig.rank))
    for (fan <- fans if fan.rank < detail.share) addFan(to, fan, detail.segments, fan.half * growth, next.segments, fan.half * nextOf(fan.rank))
    to
  }

  /** 0 in the middle of the crown, 1 at its skin */
  private def outward(place: Pga3dPoint): Double = {
    val d = place - middle
    Math.sqrt((d.x * d.x + d.z * d.z) / (kind.crownRadius * kind.crownRadius) + d.y * d.y / (halfHeight * halfHeight))
  }

  /** its colours and normals are those it has in the finest version
   *
   * @param size     of its square, metres
   * @param nextSize what it goes over into, 0 for nothing */
  private def addCard(to: PlantMesh, twig: PlantTwig, size: Double, nextSize: Double): Unit = {
    val face = Pga3dVector.crossRightHanded(twig.across, twig.way)
    val under = if (face.y > 0) -1 else 1
    val crown = (twig.root + twig.way * (0.5 * twig.size) - middle).normalizedByNorm
    val isSpruce = kind.habit == PlantHabit.Spruce

    def corner(a: Double, b: Double): Int = {
      val out = twig.way * b + twig.across * (a - 0.5) + face * (under * 0.45 * Math.abs(a - 0.5))
      val grown = twig.root + out * twig.size
      val ofClump = grown - twig.clump
      val clump = if (ofClump.norm < 0.05) up else ofClump.normalizedByNorm
      val far = Math.min(outward(grown), 1.0)
      // deep in the crown and under a clump it is darker
      val shade = if (isSpruce) 0.9 else (0.20 + 0.80 * Math.pow(far, 1.8)) * (0.84 + 0.16 * clump.y) * (0.78 + 0.22 * b)
      to.point(twig.root + out * size, twig.root + out * nextSize, crown * 0.75 + clump * 0.75 + up * 0.35 + twig.across * (0.5 * (a - 0.5)),
        if (kind.habit == PlantHabit.Bare) PlantAtlas.bare(a, b) else PlantAtlas.leafy(twig.picture, a, b), twig.tint * shade)
    }

    val outline = outlines(twig.picture)
    val (left, right) = (outline.left, outline.right)
    val (foot, tip) = (corner(0.5, 0), corner(0.5, outline.end))
    to.quad(corner(0.5 - left.nearWide, left.nearAt), foot, tip, corner(0.5 - left.farWide, left.farAt))
    to.quad(foot, corner(0.5 + right.nearWide, right.nearAt), corner(0.5 + right.farWide, right.farAt), tip)
  }

  /** its colours and normals are those of its two ends, so they are the same with fewer segments */
  private def addFan(to: PlantMesh, fan: PlantFan, segments: Int, half: Double, nextSegments: Int, nextHalf: Double): Unit = {
    // two halves as a roof, and one that hangs
    for (wing <- 0 until 3) {
      val aside = if (wing == 2) Pga3dVector(0, -0.75, 0) else fan.side * (if (wing == 0) 1.0 else -1.0) - up * 0.42

      def normalAt(end: Pga3dPoint): Pga3dVector = {
        val out = Pga3dVector(end.x, 0, end.z)
        ((if (out.norm < 0.02) up else out.normalizedByNorm) * 0.8 + up * (if (wing == 2) 0.15 else 0.75) + (if (wing == 2) Pga3dVector(0, 0, 0) else aside * 0.35)).normalizedByNorm
      }

      def shadeAt(end: Pga3dPoint, isEdge: Boolean): Double = {
        val level = Math.clamp((end.y / kind.height - kind.crownFrom) / (1 - kind.crownFrom), 0.0, 1.0)
        val far = Math.min(Math.hypot(end.x, end.z) / (kind.crownRadius * Math.max(1 - level, 0.1)), 1.0)
        (0.04 + 0.96 * far) * (if (wing == 2) (if (isEdge) 0.45 else 0.7) else if (isEdge) 0.9 else 1.0)
      }

      def point(t: Double, isEdge: Boolean): Int = {
        val off = if (isEdge) aside * fan.half else Pga3dVector(0, 0, 0)
        val (root, tip) = (fan.at(0) + off, fan.at(1) + off)
        to.point(fan.within(segments, t) + (if (isEdge) aside * half else Pga3dVector(0, 0, 0)), fan.within(nextSegments, t) + (if (isEdge) aside * nextHalf else Pga3dVector(0, 0, 0)),
          normalAt(root) * (1 - t) + normalAt(tip) * t, PlantAtlas.leafy(fan.picture, if (isEdge) (if (wing == 0) 0.0 else 1.0) else 0.5, t),
          fan.tint * (shadeAt(root, isEdge) * (1 - t) + shadeAt(tip, isEdge) * t))
      }

      var (on, edge) = (point(0, isEdge = false), point(0, isEdge = true))
      for (i <- 1 to segments) {
        val t = i.toDouble / segments
        val (nextOn, nextEdge) = (point(t, isEdge = false), point(t, isEdge = true))
        to.quad(on, edge, nextEdge, nextOn)
        on = nextOn
        edge = nextEdge
      }
    }
  }

  private def addTrunk(to: PlantMesh, detail: PlantDetail, next: PlantDetail): Unit = {
    def ringsOf(detail: PlantDetail): Array[Int] = trunk.indices.filter(i => i % detail.rings == 0 || i == trunk.length - 1).toArray

    // roots go apart at the ground
    def radius(i: Int, angle: Double): Double = {
      val height = trunkRings(i)
      val foot = if (kind.habit == PlantHabit.Bush) 0 else Math.max(0, 1 - height * trunkHeight / (5 * kind.trunkRadius))
      trunkRadiusAt(height) * (1 + 0.45 * foot * foot * (1 + 0.45 * Math.sin(5 * angle + bend)))
    }

    val rings = ringsOf(detail)
    val left = ringsOf(next)
    // a ring that goes lies on the line between its neighbours before it does
    val ends = rings.map(ring => (from = left.findLast(_ <= ring).get, to = left.find(_ >= ring).get))
    val shares = rings.indices.map(i => if (ends(i).from == ends(i).to) 0.0 else (trunkRings(rings(i)) - trunkRings(ends(i).from)) / (trunkRings(ends(i).to) - trunkRings(ends(i).from)))
    val nextLine = Array.tabulate(rings.length)(i => trunk(ends(i).from) + (trunk(ends(i).to) - trunk(ends(i).from)) * shares(i))
    addTube(to, rings.map(trunk(_)), nextLine, detail.sides)((i, angle) => detail.trunk * broad(detail.sides) * radius(rings(i), angle)) { (i, angle) =>
      next.trunk * broad(next.sides) * (radius(ends(i).from, angle) * (1 - shares(i)) + radius(ends(i).to, angle) * shares(i))
    } { i =>
      val height = trunk(rings(i)).y / kind.height
      val underCrown = Math.clamp((height - kind.crownFrom) * 5, 0.0, 1.0)
      // the bark of a pine is grey below and red above
      val old = if (kind.habit == PlantHabit.Pine) 1 - Math.clamp((height - 0.15) / 0.3, 0.0, 1.0) else 0.0
      val aged = LinearColor(1 - 0.45 * old, 1 - 0.18 * old, 1 - 0.05 * old)
      aged * ((if (height < 0.02) 0.7 else 1) * (1 - (if (kind.habit == PlantHabit.Bare) 0 else 0.5) * underCrown))
    }
  }

  private def addBough(to: PlantMesh, bough: PlantBough, detail: PlantDetail, next: PlantDetail): Unit = {
    val last = bough.line.length - 1
    // of a birch only the trunk is white
    val color = if (kind.isWhite) LinearColor(0.17, 0.125, 0.10) else LinearColor(0.85, 0.85, 0.85)
    val nextBroad = if (bough.radius > next.leastBough) broad(next.boughSides) else 0.0
    def radius(i: Int): Double = bough.radius * (1 - 0.75 * i / last)
    addTube(to, bough.line, bough.line, detail.boughSides)((i, _) => broad(detail.boughSides) * radius(i))((i, _) => nextBroad * radius(i)) { i =>
      color * (if (kind.habit == PlantHabit.Bare) 1 else 0.35 + 0.55 * Math.min(outward(bough.line(i)), 1))
    }
  }

  private def addTube(to: PlantMesh, line: Array[Pga3dPoint], nextLine: Array[Pga3dPoint], sides: Int)(radius: (Int, Double) => Double)(nextRadius: (Int, Double) => Double)(color: Int => LinearColor): Unit = {
    var before = Array.empty[Int]
    for (i <- line.indices) {
      val way = (line(Math.min(i + 1, line.length - 1)) - line(Math.max(i - 1, 0))).normalizedByNorm
      val side = if (Math.abs(way.y) > 0.9) Pga3dVector.crossRightHanded(way, Pga3dVector(0, 0, 1)).normalizedByNorm else levelAcross(way)
      val other = Pga3dVector.crossRightHanded(way, side)
      val ring = Array.tabulate(sides + 1) { j =>
        val angle = 2 * Math.PI * (j % sides) / sides
        val out = side * Math.cos(angle) + other * Math.sin(angle)
        to.point(line(i) + out * radius(i, angle), nextLine(i) + out * nextRadius(i, angle), out, PlantAtlas.bark(j.toDouble / sides, i % 2), color(i))
      }
      if (i > 0) for (j <- 0 until sides) to.quad(before(j), before(j + 1), ring(j + 1), ring(j))
      before = ring
    }
  }
}


private[nature] object PlantGrower {
  private val up = Pga3dVector(0, 1, 0)
  /** radians from a bough to the next, so none stands over another */
  private val golden = Math.PI * (3 - Math.sqrt(5))
  private inline val tiers = 21
  /** shares of the height of a trunk */
  private val trunkRings = Array(-0.04, 0.0, 0.02, 0.06, 0.13, 0.22, 0.32, 0.42, 0.52, 0.63, 0.75, 0.88, 1.0)

  /** how much larger those are that stay, for what is not there */
  private def growthOf(ranks: ArrayBuffer[Double], detail: PlantDetail): Double = Math.pow(ranks.length.toDouble / ranks.count(_ < detail.share), 0.38)

  /** times the radius of a round thing, for one of so many sides that is as broad from all around in the mean */
  private def broad(sides: Int): Double = Math.PI / (sides * Math.sin(Math.PI / sides))

  /** unit, level, on the left of `way`; any for one that goes straight up */
  private def levelAcross(way: Pga3dVector): Pga3dVector = {
    val across = Pga3dVector.crossRightHanded(way, up)
    if (across.norm < 0.05) Pga3dVector(1, 0, 0) else across.normalizedByNorm
  }

  private def along(line: Array[Pga3dPoint], share: Double): Pga3dPoint = {
    val at = Math.clamp(share, 0.0, 1.0) * (line.length - 1)
    val i = Math.min(at.toInt, line.length - 2)
    line(i) + (line(i + 1) - line(i)) * (at - i)
  }

}
