package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class HouseBodySuite extends AnyFunSuite {
  private def shape(outline: (Double, Double)*)(holes: Seq[(Double, Double)]*): GroundShape =
    GroundShape.of(Jts.factory.createPolygon(Jts.ring(ring(outline)), holes.map(hole => Jts.ring(ring(hole))).toArray).nn).head

  private def ring(points: Seq[(Double, Double)]): FlatArray[GroundPoint] = FlatArray.from(points.map((x, z) => GroundPoint(x, z)))

  private def round(sides: Int, radius: Double): Seq[(Double, Double)] = Seq.tabulate(sides)(i => (radius * Math.cos(2 * Math.PI * i / sides), radius * Math.sin(2 * Math.PI * i / sides)))

  private def box(width: Double, depth: Double): Seq[(Double, Double)] = Seq((0.0, 0.0), (width, 0.0), (width, depth), (0.0, depth))

  private def star(random: Random): GroundShape = {
    val corners = 3 + random.nextInt(14)
    shape(Seq.tabulate(corners) { i =>
      val angle = 2 * Math.PI * (i + 0.7 * random.nextDouble()) / corners
      val radius = random.between(4.0, 18.0)
      (radius * Math.cos(angle), radius * Math.sin(angle))
    }*)()
  }

  private val shapes: Map[String, GroundShape] = Map(
    "box" -> shape(box(20, 9)*)(),
    "square" -> shape(box(10, 10)*)(),
    "L" -> shape((0, 0), (20, 0), (20, 8), (8, 8), (8, 22), (0, 22))(),
    "T" -> shape((0, 0), (30, 0), (30, 8), (19, 8), (19, 20), (11, 20), (11, 8), (0, 8))(),
    "U" -> shape((0, 0), (30, 0), (30, 25), (22, 25), (22, 8), (8, 8), (8, 25), (0, 25))(),
    "cross" -> shape((10, 0), (20, 0), (20, 10), (30, 10), (30, 20), (20, 20), (20, 30), (10, 30), (10, 20), (0, 20), (0, 10), (10, 10))(),
    "a court" -> shape(box(40, 40)*)(Seq((12, 12), (28, 12), (28, 28), (12, 28))),
    "two courts" -> shape(box(60, 30)*)(Seq((10, 10), (25, 10), (25, 20), (10, 20)), Seq((35, 8), (50, 10), (48, 22), (36, 20))),
    "round" -> shape(round(24, 9)*)(),
    "a comb" -> shape((0, 0), (50, 0), (50, 20), (40, 20), (40, 6), (30, 6), (30, 20), (20, 20), (20, 6), (10, 6), (10, 20), (0, 20))(),
    "a triangle" -> shape((0, 0), (15, 2), (4, 12))(),
    "a sliver" -> shape((0, 0), (30, 0), (30, 0.4), (0, 0.5))(),
    "a skew one" -> shape((0, 0), (17.3, 1.1), (18.9, 9.2), (9.5, 8.3), (8.9, 14.1), (-0.7, 13.2))(),
    "a needle" -> shape((0, 0), (40, 0), (40, 10), (0.3, 0.2))())

  private def check(name: String, shape: GroundShape, body: HouseBody): Unit = {
    val faces = body.faces
    assert(faces.nonEmpty, name)
    for (face <- faces; i <- 0 until face.corners.size) assert(face.corners(i).x.isFinite && face.corners(i).y.isFinite && face.corners(i).z.isFinite, name)
    assert(faces.forall(face => face.triangles.nonEmpty && face.triangles.forall(i => i >= 0 && i < face.corners.size)), name)

    var open = Pga3dVector(0, 0, 0)
    var volume = 0.0
    var whole = 0.0
    for (face <- faces; t <- face.triangles.indices by 3) {
      val (a, b, c) = (face.corners(face.triangles(t)), face.corners(face.triangles(t + 1)), face.corners(face.triangles(t + 2)))
      val area = Pga3dVector.crossRightHanded(b - a, c - a) * 0.5
      open = open + area
      whole += area.norm
      volume += (a.x * area.x + a.y * area.y + a.z * area.z) / 3
    }
    // a round dome stands on the flat roof of an angular house, without a floor of its own
    if (shape.outline.size < 8 && (body.roof.shape == RoofShape.Dome || body.roof.shape == RoofShape.Onion)) open = Pga3dVector(open.x, 0, open.z)
    assert(open.norm < 0.05 + 0.002 * whole, s"$name: it is open by $open of $whole m²")
    val walls = shape.area * 9
    assert(volume > walls * 0.98 - 0.2 && volume < walls + 1.7 * shape.area * 5 + 60, s"$name: $volume m³ over $walls")
    for (face <- faces if face.side == HouseSide.Roof && body.roof.shape != RoofShape.Onion) assert(face.normal.y > 0, s"$name: a roof that looks down, ${face.normal}")
    for (face <- faces if face.side == HouseSide.Wall) {
      val (a, b) = (face.corners(0), face.corners(1))
      val within = Pga3dPoint((a.x + b.x) / 2 - face.normal.x * 0.01, 0, (a.z + b.z) / 2 - face.normal.z * 0.01)
      assert(shape.contains(within.x, within.z), s"$name: a wall that looks inwards")
    }
  }

  test("over any outline and of any shape a house is closed, its walls look outwards and its roof up") {
    for ((name, outline) <- shapes; roof <- RoofShape.values; overhang <- Seq(0.0, 0.4); fall <- Seq(GroundPoint(0, 1), GroundPoint(1, 0))) {
      val body = HouseBody.of(outline, HouseRoof(roof, rise = 5, fall, overhang, parapet = 0.5), bottom = -1, eaves = 8, hasFloor = true)
      check(s"$roof on $name", outline, body)
    }
  }

  test("what the map calls a house, star-shaped and wild, is closed too") {
    val random = new Random(1)
    var stoodIn = 0
    for (i <- 0 until 3000) {
      val outline = star(random)
      val roof = RoofShape.values(i % RoofShape.values.length)
      val body = HouseBody.of(outline, HouseRoof(roof, rise = 5, GroundPoint(0, 1), overhang = 0.3, parapet = 0.4), bottom = -1, eaves = 8, hasFloor = true)
      check(s"$roof on number $i, ${outline.outline.size} corners", outline, body)
      if (body.roof.shape != roof) stoodIn += 1
    }
    assert(stoodIn < 15)
  }

  test("a roof lies once over each place of the house") {
    for ((name, outline) <- shapes; roof <- Seq(RoofShape.Hipped, RoofShape.Gabled, RoofShape.HalfHipped, RoofShape.Mansard, RoofShape.Gambrel, RoofShape.Round)) {
      val body = HouseBody.of(outline, HouseRoof(roof, rise = 5, GroundPoint(0, 1)), bottom = 0, eaves = 8)
      val covered = body.faces.filter(_.side == HouseSide.Roof).map(_.areaVector.y).sum
      assert(body.roof.shape == roof, name)
      assert(Math.abs(covered - outline.area) < 0.05 + 0.003 * outline.area, s"$roof on $name: $covered of ${outline.area} m²")
    }
  }

  test("a box with a gabled roof has two slopes, two gables and four walls, and the ridge lies across the fall") {
    val body = HouseBody.of(shapes("box"), HouseRoof(RoofShape.Gabled, rise = 4, GroundPoint(0, 1), overhang = 0.4), bottom = 0, eaves = 6)
    val gables = body.faces.filter(_.side == HouseSide.Gable)
    val ridge = body.faces.flatMap(face => ArraySeq.tabulate(face.corners.size)(face.corners(_))).filter(_.y > 9.99)

    assert(body.faces.count(_.side == HouseSide.Wall) == 4 && gables.length == 2)
    assert(gables.forall(gable => Math.abs(gable.normal.x) > 0.999))
    assert(body.faces.count(_.side == HouseSide.Roof) == 2)
    assert(ridge.nonEmpty && ridge.forall(point => Math.abs(point.z - 4.5) < 0.02) && Math.abs(ridge.map(_.x).max - 20) < 0.02 && Math.abs(ridge.map(_.x).min) < 0.02)
  }

  test("a wing has a gable of its own") {
    val body = HouseBody.of(shapes("T"), HouseRoof(RoofShape.Gabled, rise = 4, GroundPoint(0, 1)), bottom = 0, eaves = 6)
    assert(body.faces.count(_.side == HouseSide.Gable) == 3)
  }

  test("corners that the map has within a straight wall are left out, and what is a house stays one") {
    val simple = HouseOutline.simplified(shape((0, 0), (5, 0.02), (10, 0), (10, 8), (4, 8), (0, 8))(), tolerance = 0.05)
    assert(simple.outline.size == 4 && Math.abs(simple.area - 80) < 0.2)
    assert(HouseOutline.simplified(shape(round(12, 0.3)*)(), tolerance = 1).area > 0.05)
  }
}
