package me.kright.prostor.nature.ground

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dEdge
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.nature.{Land, Plot}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A strip of the ground around each [[Plot]]: from its border out over the gap before the drawn ground and into that, by `rim_moved.glsl`. */
private[nature] final class PlotRim(land: Land)(using Arena) {
  import PlotRim.*

  def model: Model = Model(Node("rim", children = land.plots.flatMap(_.border).flatMap(piecesOf)))

  private def piecesOf(ring: Array[Pga3dPoint]): ArraySeq[Node] = {
    val corners = ring.map(corner => Pga3dPoint(corner.x, land.heightAround(corner.x, corner.z), corner.z))
    val points = ArraySeq.unsafeWrapArray(Plot.divided(corners, spacings.head))
    ArraySeq.from((0 until points.length by ofPiece).map { first =>
      val origin = points(first)
      val versions = spacings.map(spacing => meshOf(points, kept(points, first, Math.min(first + ofPiece, points.length), spacing), origin))
      Node("rim", Placement.at(origin.x, origin.y, origin.z), ArraySeq(MeshPart(Mesh.ofVersions("rim", versions.zip(spacings.map(errorOf))*), PlotMaterials.rim)))
    })
  }

  /** numbers of the points that a version goes through: its ends, each corner, and between them so few that a chord is no longer than `spacing` and nowhere off by more than `errorOf` it */
  private def kept(points: ArraySeq[Pga3dPoint], first: Int, last: Int, spacing: Double): ArraySeq[Int] = {
    def isChord(from: Int, to: Int): Boolean = {
      val chord = Pga3dEdge(points(from), points(to % points.length))
      chord.magnitude <= 1.01 * spacing && (from + 1 until to).forall(i => chord.distanceTo(points(i)) <= errorOf(spacing))
    }

    val found = ArrayBuffer(first)
    for (i <- first + 1 until last) if (Math.abs(turnAt(points, i)) > least || !isChord(found.last, i + 1)) found += i
    ArraySeq.from(found += last)
  }

  /** radians, positive where a plot has a corner that stands out */
  private def turnAt(points: ArraySeq[Pga3dPoint], i: Int): Double = {
    val (before, after) = (awayFrom(points, i - 1), awayFrom(points, i))
    Math.atan2(before.x * after.z - before.z * after.x, before.x * after.x + before.z * after.z)
  }

  /** unit vector from the plot at the side that begins at a point */
  private def awayFrom(points: ArraySeq[Pga3dPoint], i: Int): Pga3dVector = {
    val way = points(Math.floorMod(i + 1, points.length)) - points(Math.floorMod(i, points.length))
    val length = Math.hypot(way.x, way.z)
    Pga3dVector(way.z / length, 0, -way.x / length)
  }

  private def meshOf(points: ArraySeq[Pga3dPoint], through: ArraySeq[Int], origin: Pga3dPoint): Mesh = {
    // around a corner that stands out as a fan
    val columns = through.flatMap { i =>
      val at = points(i % points.length)
      val (before, turn) = (awayFrom(points, i - 1), turnAt(points, i))
      val steps = if (turn > least) Math.ceil(turn / (Math.PI / 4) - 1e-6).toInt else 0
      val turns = if (steps == 0) ArraySeq(turn / 2) else ArraySeq.tabulate(steps + 1)(turn * _ / steps)
      turns.map { angle =>
        val away = Pga3dVector(before.x * Math.cos(angle) - before.z * Math.sin(angle), 0, before.x * Math.sin(angle) + before.z * Math.cos(angle))
        (at = at, away = away, free = freeBefore(at, away))
      }
    }
    val places = FlatArray.from(columns.flatMap(column => ArraySeq.fill(rows)(Pga3dPoint(0, 0, 0) + (column.at - origin))))
    val uvs = FlatArray.from(columns.flatMap { column =>
      val rise = land.heightAround(column.at.x + column.away.x * meets * column.free, column.at.z + column.away.z * meets * column.free) - column.at.y
      val share = Math.clamp(rise / highest, -0.49, 0.49)
      ArraySeq(0.0, 0.0, share, share).zipWithIndex.map((share, row) => Uv(row + share, column.free))
    })
    val normals = FlatArray.from(columns.flatMap(column => ArraySeq.fill(rows)(column.away)))
    val triangles = Array.tabulate(columns.length - 1, rows - 1) { (column, row) =>
      val corner = column * rows + row
      Array(corner, corner + rows, corner + rows + 1, corner, corner + rows + 1, corner + 1)
    }.flatten.flatten
    Mesh("rim", places, triangles, uvs, normals)
  }

  /** metres that the strip may be wide, or it would come into another side of the plot or into another one */
  private def freeBefore(at: Pga3dPoint, away: Pga3dVector): Double = {
    // a bit over the middle between two sides, so that what comes from both leaves nothing out
    def isFree(far: Double): Boolean = land.fromPlot(at.x + away.x * far, at.z + away.z * far, within = far) >= 0.45 * far

    var free = 0.0
    var taken = 0.0625
    while (taken <= reach && isFree(taken)) {
      free = taken
      taken *= 2
    }
    if (taken <= reach) for (_ <- 0 until 5) {
      val middle = 0.5 * (free + taken)
      if (isFree(middle)) free = middle else taken = middle
    }
    free
  }
}


private[nature] object PlotRim {
  /** texels before a plot where the ground ends. Half of the way across a texel and a bit more: so a plot narrower than that is not lost between two */
  inline val gap = 0.75
  /** texels to which the strip goes */
  private inline val wide = 1.5
  /** times that, where it is under the ground */
  private inline val flat = 1.7
  /** of the room for a strip, where that of the other side is met if both follow the land: a bit over the middle */
  private inline val meets = 0.8
  /** metres, twice what the land may rise under such a strip */
  private inline val highest = 1024.0
  /** metres that a vertex moves at most: `wide * flat` texels of the last window, and heights */
  inline val reach = 256.0
  /** metres between the points of each version */
  private val spacings: ArraySeq[Double] = ArraySeq(0.5, 1, 4, 16, 64)
  /** Metres, 0 for the first. Twice as much, and a ray at 5 km went between a chord and the program's ground and under that */
  private def errorOf(spacing: Double): Double = if (spacing == spacings.head) 0 else 0.005 * spacing
  /** Metres from the eye to the ball around a piece, that is larger than it by `reach`: the ground there has cells half as wide as the next version. */
  val distances: ArraySeq[Double] = ArraySeq(10, 60, 400, 1500)
  /** points of a piece */
  private inline val ofPiece = 128
  /** radians: a sharper turn is a corner */
  private inline val least = 0.35
  private inline val rows = 4

  val glsl: String =
    s"""const int rimFoot = 0;
       |const int rimBorder = 1;
       |const int rimCrest = 2;
       |const float rimWide = $wide;
       |const float rimFlat = $flat;
       |const float rimMeets = $meets;
       |const float rimHighest = $highest;
       |""".stripMargin
}
