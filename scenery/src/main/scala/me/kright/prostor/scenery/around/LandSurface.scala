package me.kright.prostor.scenery.around

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.{FastRange, SrgbCurve}
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.region.surface.Sheet
import me.kright.prostor.scenery.WideSquare
import me.kright.prostor.scenery.streets.StreetMaterials

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The ground of a [[WideSquare]] with a picture on it, the tops of its woods over it, its water, and by night the light of its streets.
 *
 * @param dryness of [[me.kright.prostor.region.surface.DrySummer]] */
final class LandSurface(wide: WideSquare, dryness: Double) {
  import LandSurface.*
  import WideSquare.net
  import wide.map
  import wide.square.{middleX, middleZ, north, side, west}

  private val name = s"${west.toInt} ${north.toInt} $side"
  private val light = if (side > WideSquare.farthestHouses) lightWithWindows else lampLight
  private val painter = new LandPainter(map.step, wide, dryness)

  /** its zero is the middle of the square, at height 0 */
  def model(using Arena): Model = {
    val material = if (wide.hasCells) StreetMaterials.far(pictureOfRegion, light, lamps) else
      Material("land", baseColorMap = picture, roughness = 0.95, diffuseRoughness = 0.7, specular = 0.3, emission = if (isLit) light else LinearColor.black, emissionMap = lamps)
    val ground = if (wide.hasCells) relief().parts("land", material) else
      wide.ground.mesh.map(mesh => MeshPart(mesh, material, limits = LodLimits(most = 1))) ++ LandSheets.sheet(wide.ground.water, wide.land, middleX, middleZ).parts("water", StreetMaterials.stillWater)
    Model(new Node("land", parts = ArraySeq.from(ground ++ woods.map(mesh => MeshPart(mesh, material, limits = LodLimits(most = 2))))))
  }

  private def picture(using Arena): Texture =
    new Texture(RawImage(s"land $name", map.columns, map.rows) { (column, row) =>
      painter.paint(column, row)
      0xff000000 | byteOf(painter.r) << 16 | byteOf(painter.g) << 8 | byteOf(painter.b)
    }, Wrap.Clamp, Wrap.Clamp, smooth = true)

  /** a texel is the mean of several points; its alpha is the share of them that is dry */
  private def pictureOfRegion(using Arena): Texture = {
    val times = map.columns / texelsOfRegion
    new Texture(RawImage(s"land $name", texelsOfRegion, texelsOfRegion) { (x, y) =>
      var r, g, b, dry = 0.0
      for (row <- FastRange(y * times, (y + 1) * times); column <- FastRange(x * times, (x + 1) * times)) {
        if (map(column, row) != LandUse.Water) {
          painter.paint(column, row)
          r += painter.r
          g += painter.g
          b += painter.b
          dry += 1
        }
      }
      // colours of dry land alone, or shores would be dark
      if (dry == 0) byteOf(StreetMaterials.river.r) << 16 | byteOf(StreetMaterials.river.g) << 8 | byteOf(StreetMaterials.river.b)
      else Math.round(255 * dry / (times * times)).toInt << 24 | byteOf(r / dry) << 16 | byteOf(g / dry) << 8 | byteOf(b / dry)
    }, Wrap.Clamp, Wrap.Clamp, smooth = true)
  }

  private def isLit: Boolean = map.has(LandUse.Town) || map.has(LandUse.Works) || map.has(LandUse.Roof)

  /** Light of street lamps on the ground, there by day too, when nobody sees it; null where nobody lives. */
  private def lamps(using Arena): Texture | Null = if (!isLit) null else {
    val times = map.columns / texelsOfLamps
    new Texture(RawImage(s"lamps $name", texelsOfLamps, texelsOfLamps) { (x, y) =>
      var sum = 0.0
      for (row <- FastRange(y * times, (y + 1) * times); column <- FastRange(x * times, (x + 1) * times)) sum += painter.lamps(column, row)
      val light = byteOf(sum / (times * times))
      0xff000000 | light << 16 | light << 8 | light
    }, Wrap.Clamp, Wrap.Clamp, smooth = true)
  }

  private def isWoodAt(tops: LandMap)(i: Int): Boolean = tops(i % tops.columns, i / tops.columns) == LandUse.Wood

  /** The tops of trees as one cloth, which comes down to the ground at the edge of a wood; none where a point of it would be a hill. */
  private def woods(using Arena): Option[Mesh] = {
    val step = side / tops
    val columns = tops + 1
    if (step > highest || !map.has(LandUse.Wood)) return None
    val seen = new LandMap(west, north, step, columns, columns)
    wide.fill(seen)
    val isWood = Array.tabulate(columns * columns)(isWoodAt(seen))
    if (!isWood.contains(true)) None else {
      val triangles = grid(columns, columns).grouped(3).filter(_.exists(isWood(_))).flatten.toArray
      val points = FlatArray.tabulate[Pga3dPoint](columns * columns) { i =>
        val (atX, atZ) = (west + (i % columns) * step, north + (i / columns) * step)
        val seed = LandParcels.hash(Math.floor(atX).toInt, Math.floor(atZ).toInt)
        val height = wide.height(atX, atZ) + (if (isWood(i)) 9.5 + 7 * LandParcels.share(seed, 21) else -1.5)
        val (asideX, asideZ) = if (isBorder(i, columns)) (0.0, 0.0) else ((LandParcels.share(seed, 22) - 0.5) * 0.7 * step, (LandParcels.share(seed, 23) - 0.5) * 0.7 * step)
        Pga3dPoint(-side / 2 + (i % columns) * step + asideX, height, -side / 2 + (i / columns) * step + asideZ)
      }
      Some(Mesh("woods", points, triangles, uvs = LandGround.uvs(points, side)))
    }
  }

  /** The ground as a net, the waters in it level: where they are is seen by the picture. Its border goes down under the neighbours, who are finer or coarser. */
  private def relief(): Sheet = {
    val sheet = new Sheet(middleX, middleZ)
    val step = side / net

    def vertex(column: Int, row: Int, down: Double): Int = {
      val (x, z) = (west + column * step, north + row * step)
      sheet.vertex(x, wide.relief.heights(row, column) - down, z, wide.normal(x, z, step), column.toDouble / net, row.toDouble / net, LinearColor.white)
    }

    val corners = Array.tabulate(net + 1, net + 1)((row, column) => vertex(column, row, down = 0))
    for (row <- FastRange(net); column <- FastRange(net)) {
      sheet.triangle(corners(row)(column), corners(row + 1)(column), corners(row + 1)(column + 1))
      sheet.triangle(corners(row)(column), corners(row + 1)(column + 1), corners(row)(column + 1))
    }

    def skirt(column: Int, row: Int, nextColumn: Int, nextRow: Int): Unit = {
      val (foot, nextFoot) = (vertex(column, row, down = depth * step), vertex(nextColumn, nextRow, down = depth * step))
      sheet.triangle(foot, nextFoot, corners(nextRow)(nextColumn))
      sheet.triangle(foot, corners(nextRow)(nextColumn), corners(row)(column))
    }

    for (i <- FastRange(net)) {
      skirt(0, i, 0, i + 1)
      skirt(i, net, i + 1, net)
      skirt(net, i + 1, net, i)
      skirt(i + 1, 0, i, 0)
    }
    sheet
  }
}


object LandSurface {
  /** of the ground, the woods and the lamps of wide squares, with those of the houses and the trees that are invented around a region: `LayerVersionsSuite` */
  val version = 3
  /** along a side of the map of a square, and of its picture beyond the region, where one may stand beside it */
  inline val points = 512
  private inline val texelsOfRegion = 256
  private inline val texelsOfLamps = 256
  /** squares of the woods along a side */
  private inline val tops = 72
  /** metres from point to point of woods */
  private inline val highest = 200.0
  /** of a skirt, by the step of the net */
  private inline val depth = 0.35
  /** of an asphalt under a lamp, cd/m² */
  val lampLight: LinearColor = LinearColor(0.26, 0.115, 0.034)
  /** where a square has no houses the windows and the lamps themselves are in it: by eye, that a town from 30 km is as bright as from 3 */
  private val lightWithWindows = LinearColor(1.15, 0.55, 0.20)

  private def isBorder(i: Int, columns: Int): Boolean = i % columns == 0 || i % columns == columns - 1 || i < columns || i >= columns * (columns - 1)

  private def grid(columns: Int, rows: Int): Array[Int] = {
    val triangles = new Array[Int]((columns - 1) * (rows - 1) * 6)
    var at = 0
    for (row <- 0 until rows - 1; column <- 0 until columns - 1) {
      val corner = row * columns + column
      for (vertex <- Array(corner, corner + columns, corner + columns + 1, corner, corner + columns + 1, corner + 1)) {
        triangles(at) = vertex
        at += 1
      }
    }
    triangles
  }

  /** of light, as sRGB has it */
  private def byteOf(light: Double): Int = Math.clamp(Math.round(255 * SrgbCurve.fromLinear(light.toFloat)), 0, 255)
}
