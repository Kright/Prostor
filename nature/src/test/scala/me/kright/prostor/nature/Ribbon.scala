package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A closed mountain road that a program draws by itself, in a [[Plot]] of its own: up a hill of 200 m in ten rows, whose branches lie 13.5 m apart for 60 m before each hairpin, and down on its other side. */
object Ribbon {
  val width = 8.0
  /** metres between the corners along it */
  val step = 0.67
  private val rows = 10
  private val ofPiece = 150
  private val apart = 13.5

  /** a ridge along x at z = 420 */
  private def hill(x: Double, z: Double): Double =
    20 + 200 * (1 - smoothStep(0, 520, Math.hypot(x - Math.clamp(x, -250.0, 350.0), z - 420))) + 4 * Noise.value(x / 90, z / 90)

  private val points: Array[Pga3dPoint] = {
    val found = ArrayBuffer.empty[Pga3dPoint]
    // a row goes up by 26.5 m to one side, the next one comes back `apart` above its end
    def tip(row: Int): (x: Double, z: Double) = (if (row % 2 == 0) 150 else -150, 40.0 * row + apart / 2)
    def high(row: Int): Double = hill(0, tip(row).z)
    for (row <- 0 until rows) {
      val side = if (row % 2 == 0) 1 else -1
      for (share <- Seq(0.0, 0.1, 0.2, 0.5, 0.8, 0.9, 1.0)) {
        val z = 40.0 * row - (40 - apart) * (1 - smoothStep(0.2, 0.8, share))
        found += Pga3dPoint(side * (300 * share - 150), Noise.mix(high(row - 1), high(row), 0.02 + 0.96 * share), z)
      }
      if (row < rows - 1) for (angle <- Seq(-45, 0, 45)) {
        val at = tip(row)
        found += Pga3dPoint(at.x + side * apart / 2 * Math.cos(Math.toRadians(angle)), high(row) + 0.004 * angle, at.z + apart / 2 * Math.sin(Math.toRadians(angle)))
      }
    }
    for ((x, z) <- Seq((-250, 400), (-290, 450), (-240, 500), (-100, 518), (100, 550), (250, 578), (350, 592), (372, 605), (350, 618), (200, 640), (0, 664), (-250, 692), (-272, 705), (-250, 718),
      (0, 750), (200, 776), (350, 800), (600, 850), (850, 720), (950, 400), (850, 100), (600, -120), (250, -200), (-100, -180), (-260, -110)))
      found += Pga3dPoint(x, hill(x, z), z)
    found.toArray
  }

  private val levelled: Land = Land(hill).withRoads(Road.asphalt(points, width, autoHeight = false, isClosed = true, bank = 8))
  val line: RoadLine = levelled.roadLines(0)

  /** metres along it to where the rows end */
  val hairpins: Double = 3200

  private val count = Math.round(line.length / step).toInt

  private def side(aside: Double): Array[Pga3dPoint] = Array.tabulate(count)(i => line.place(i * line.length / count, aside).pose.origin)

  val plot: Plot = {
    def area(ring: Array[Pga3dPoint]): Double = ring.indices.map(i => ring(i).x * ring((i + 1) % ring.length).z - ring((i + 1) % ring.length).x * ring(i).z).sum.abs
    val rings = ArraySeq(side(width / 2), side(-width / 2)).sortBy(area)
    new Plot(rings(1), holes = ArraySeq(rings(0)))
  }

  /** its ground is levelled to the road, and nothing of that is painted */
  def landWith(limits: GroundLimits = GroundLimits()): Land = Land(levelled.height, cover = (_, _) => 0.9, limits = limits).withPlots(plot)

  val land: Land = landWith()

  /** What the program draws: asphalt 5 m wide between two verges, each corner as high as the land, with sides that go 0.5 m down. In pieces of some 100 m. */
  def model(asphalt: Material, verge: Material, limits: LodLimits = LodLimits(most = 1))(using Arena): Model = {
    val corners = ArraySeq(-width / 2, -2.5, 2.5, width / 2).map(side(_).map(place => place.copy(y = land.heightAround(place.x, place.z))))
    val strips = ArraySeq((0, 1, verge), (1, 2, asphalt), (2, 3, verge))
    Model(Node("ribbon", children = ArraySeq.from(0 until count by ofPiece).map { first =>
      val origin = corners(0)(first)
      Node("ribbon", Placement.at(origin.x, origin.y, origin.z), strips.map { (right, left, material) =>
        val outlines = ArraySeq.from(first to Math.min(first + ofPiece, count)).map { i =>
          val (a, b) = (corners(right)(i % count), corners(left)(i % count))
          ArraySeq(a.copy(y = a.y - 0.5), b.copy(y = b.y - 0.5), b, a).flatMap(corner => ArraySeq.fill(2)(Pga3dPoint(0, 0, 0) + (corner - origin)))
        }
        MeshPart(SolidMesh.loft("ribbon", outlines), material, limits = limits)
      })
    }))
  }
}
