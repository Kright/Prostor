package me.kright.prostor.scenery.streets

import me.kright.gametools.mathutil.{FastRange, SrgbCurve}
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.*
import me.kright.prostor.region.surface.{CellGround, DrySummer, Sheet}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.around.LandUse

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The ground of a cell for who is kilometres away: some hundred triangles with a picture of it from above, 4 m a texel. A street is two pixels wide there: as triangles they would be thousands.
 *
 * @param dryness of [[DrySummer]] */
final class FarGround(ground: GroundPlan, decks: ArraySeq[BridgeDeck], dryness: Double) {
  private val (cell, heights) = (ground.cell.square, ground.cell.heights)
  private val pieces = ground.pieces
  /** its surface, to be drawn with [[picture]] */
  val relief: Sheet = new Sheet(cell.middleX, cell.middleZ)
  val bridges: Sheet = new Sheet(cell.middleX, cell.middleZ)

  addRelief()
  for (deck <- decks; (from, to) <- deck.pieces(FarGround.stepOfBridge) if ground.cell.contains((from.place + to.place) * 0.5)) addBridge(deck, from, to)

  private def addRelief(): Unit = {
    val count = FarGround.squares
    val rows = Array.tabulate(count + 1, count + 1) { (row, column) =>
      val (u, v) = (column.toDouble / count, row.toDouble / count)
      val (x, z) = (cell.west + u * RegionCell.side, cell.north + v * RegionCell.side)
      relief.vertex(x, heights.seen(x, z), z, heights.bedNormal(x, z), u, v, LinearColor.white)
    }
    for (row <- FastRange(count); column <- FastRange(count)) {
      relief.triangle(rows(row)(column), rows(row + 1)(column), rows(row + 1)(column + 1))
      relief.triangle(rows(row)(column), rows(row + 1)(column + 1), rows(row)(column + 1))
    }
    // beside a cell that is drawn finer the borders do not fit: a skirt closes the gap
    val rim = Vector.tabulate(count)(i => (0, count - i)) ++ Vector.tabulate(count)(i => (i, 0)) ++ Vector.tabulate(count)(i => (count, i)) ++ Vector.tabulate(count)(i => (count - i, count))
    for (i <- rim.indices) {
      def vertex(at: (Int, Int), down: Double): Int = {
        val (u, v) = (at(1).toDouble / count, at(0).toDouble / count)
        val (x, z) = (cell.west + u * RegionCell.side, cell.north + v * RegionCell.side)
        relief.vertex(x, heights.seen(x, z) - down, z, CellGround.up, u, v, LinearColor.white)
      }
      val (a, b) = (rim(i), rim((i + 1) % rim.length))
      val (top, next, foot, nextFoot) = (vertex(a, 0), vertex(b, 0), vertex(a, 4), vertex(b, 4))
      relief.triangle(foot, nextFoot, next)
      relief.triangle(foot, next, top)
    }
  }

  private def addBridge(deck: BridgeDeck, from: DeckPoint, to: DeckPoint): Unit = {
    val way = to.place - from.place
    if (way.length < 0.1) return
    val right = way.right * (1 / way.length)
    val middle = (from.place + to.place) * 0.5
    def reach(aside: GroundPoint): Double = Iterator.iterate(1.0)(_ + 1).takeWhile(out => out < 25 && deck.contains(middle.x + aside.x * out, middle.z + aside.z * out)).foldLeft(1.0)((_, out) => out)
    val (toRight, toLeft) = (reach(right), reach(right * -1))
    val (a, b, c, d) = (from.place + right * toRight, to.place + right * toRight, to.place - right * toLeft, from.place - right * toLeft)
    val side = if (deck.isStone) GroundCover.Ashlar.ordinal else GroundCover.Concrete.ordinal
    val rail = if (deck.isStone) 1.0 else 0.2
    val depth = if (deck.isStone) 2.5 else 1.2
    bridges.quad(a.at(from.y), b.at(to.y), c.at(to.y), d.at(from.y), if (deck.isForCars) GroundCover.Asphalt.ordinal else GroundCover.Setts.ordinal, 0, LinearColor.white)
    bridges.quad(b.at(to.y - depth), a.at(from.y - depth), a.at(from.y + rail), b.at(to.y + rail), side, 0, LinearColor.white)
    bridges.quad(d.at(from.y - depth), c.at(to.y - depth), c.at(to.y + rail), d.at(from.y + rail), side, 0, LinearColor.white)
  }

  /** the ground from above, and where lamps light it, null for nowhere */
  def pictures(using Arena): (ground: Texture, lamps: Texture | Null) = {
    val fine = 2 * FarGround.texels
    val step = RegionCell.side / fine
    val (red, green, blue, dry, lit) = (new Array[Float](fine * fine), new Array[Float](fine * fine), new Array[Float](fine * fine), new Array[Float](fine * fine), new Array[Float](fine * fine))
    for (triangle <- FastRange(pieces.triangles)) {
      val region = pieces.regions(triangle)
      val kind = ground.uses(region)
      val isDry = kind != RegionGroundKind.Water
      val sample = pieces.samples(region)
      val (a, b, c) = (pieces.points(pieces.corners(3 * triangle)), pieces.points(pieces.corners(3 * triangle + 1)), pieces.points(pieces.corners(3 * triangle + 2)))
      val built = if (kind == RegionGroundKind.Yard) ground.built.at((a.x + b.x + c.x) / 3, (a.z + b.z + c.z) / 3) else 0
      val light = LandUse.of(kind).lampLight(ground.built.at((a.x + b.x + c.x) / 3, (a.z + b.z + c.z) / 3)).toFloat
      val cover = GroundCover.of(kind, ground.surfaces(region))
      val mean = if (kind == RegionGroundKind.Stream || kind == RegionGroundKind.Basin) StreetMaterials.river else if (kind == RegionGroundKind.Wood) FarGround.underWood else cover.meanColor(built, sample, dryness)
      val (top, bottom) = (Math.min(a.z, Math.min(b.z, c.z)), Math.max(a.z, Math.max(b.z, c.z)))
      for (row <- FastRange(Math.max(0, Math.ceil((top - cell.north) / step - 0.5).toInt), Math.min(fine, Math.ceil((bottom - cell.north) / step - 0.5).toInt))) {
        val z = cell.north + (row + 0.5) * step
        var (left, right) = (Double.PositiveInfinity, Double.NegativeInfinity)
        def cross(from: GroundPoint, to: GroundPoint): Unit = if (from.z <= z != to.z <= z) {
          val x = from.x + (to.x - from.x) * (z - from.z) / (to.z - from.z)
          left = Math.min(left, x)
          right = Math.max(right, x)
        }
        cross(a, b)
        cross(b, c)
        cross(c, a)
        for (column <- FastRange(Math.max(0, Math.ceil((left - cell.west) / step - 0.5).toInt), Math.min(fine, Math.ceil((right - cell.west) / step - 0.5).toInt))) {
          val i = row * fine + column
          val x = cell.west + (column + 0.5) * step
          val pattern = if (cover == GroundCover.Rock) GroundPattern.ofRock(x, heights.land(x, z), z, heights.bedNormal(x, z)) else GroundPattern.color(cover, x, z)
          val color = if (pattern != null) DrySummer.tinted(pattern, cover, dryness) else mean
          red(i) = color.r.toFloat
          green(i) = color.g.toFloat
          blue(i) = color.b.toFloat
          dry(i) = if (isDry) 1 else 0
          lit(i) = light
        }
      }
    }
    def texture(name: String)(color: (Array[Float] => Float) => Int): Texture =
      new Texture(RawImage(s"$name ${cell.ix} ${cell.iz}", FarGround.texels, FarGround.texels) { (x, y) =>
        val first = 2 * y * fine + 2 * x
        color(of => of(first) + of(first + 1) + of(first + fine) + of(first + fine + 1))
      }, Wrap.Clamp, Wrap.Clamp, smooth = true)
    val seen = texture("far ground") { sum =>
      val weight = Math.max(sum(dry), 0.01f)
      // colours of dry land alone, or shores would be dark
      def channel(of: Array[Float]): Int = Math.clamp((SrgbCurve.fromLinear(sum(of) / (if (sum(dry) > 0) weight else 4)) * 255).round, 0, 255)
      Math.clamp((sum(dry) * 63.75f).round, 0, 255) << 24 | channel(red) << 16 | channel(green) << 8 | channel(blue)
    }
    val lamps = if (!lit.exists(_ > 0)) null else texture("far lamps") { sum =>
      val light = Math.clamp((SrgbCurve.fromLinear(sum(lit) / 4) * 255).round, 0, 255)
      0xff000000 | light << 16 | light << 8 | light
    }
    (seen, lamps)
  }
}


object FarGround {
  /** along a side of a cell */
  val texels = 128
  private val squares = 12
  /** metres */
  private val stepOfBridge = 24.0
  /** As dark as the lower half of a crown: from afar there are no shadows of trees, and each gap between two of them was a light spot. */
  private val underWood = LinearColor(0.028, 0.045, 0.016)
}
