package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*

import java.awt.image.BufferedImage
import java.awt.{Color, RenderingHints}
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What no file brings to a [[TestStreet]]: hills, asphalt, trees and bushes. */
object StreetShapes {
  /** from the middle of the road to its edge */
  val halfRoad = 5.0

  /** level along the road, hills aside */
  def height(x: Double, z: Double): Double = {
    val away = Math.clamp((Math.abs(x) - halfRoad - 3) / 60, 0.0, 1.0)
    away * away * (9 + 7 * Math.sin(x * 0.021 + 1) + 6 * Math.cos(z * 0.017 + x * 0.008)) - 0.03
  }

  def hills(using Arena): Mesh = MeshShapes.terrain(cells = 250, minX = -500, minZ = -250, side = 1000, height)

  def road(using Arena): Mesh = {
    val rows = 200
    val points = Array.tabulate(2 * (rows + 1))(i => Pga3dPoint(if (i % 2 == 0) halfRoad else -halfRoad, 0, -250 + 1000.0 * (i / 2) / rows))
    val triangles = Array.tabulate(rows)(row => Array(0, 1, 3, 0, 3, 2).map(2 * row + _)).flatten
    Mesh("road", FlatArray.from(points), triangles, uvs = FlatArray.from(points.map(p => Uv(p.x, p.z))))
  }

  /** dashes along the middle of the road */
  def line(using Arena): Mesh = {
    val count = 125
    val points = Array.tabulate(count * 4)(i => Pga3dPoint(if (i % 2 == 0) 0.08 else -0.08, 0.01, -250 + 8 * (i / 4) + 3 * (i / 2 % 2)))
    val triangles = Array.tabulate(count)(dash => Array(0, 1, 3, 0, 3, 2).map(4 * dash + _)).flatten
    Mesh("line", FlatArray.from(points), triangles)
  }

  /** Two tracks of tyres in the plane of the road, `width` metres each, of a car that braked aslant from the right lane into the left one. */
  def tracks(width: Double)(using Arena): Mesh = {
    val rows = 60
    val points = for (tyre <- ArraySeq(0, 1); row <- ArraySeq.range(0, rows + 1); side <- ArraySeq(0, 1)) yield {
      val share = row / rows.toDouble
      Pga3dPoint(-2.6 + 4 * share * share + 1.4 * tyre + width * side, 0, 9 + 34 * share)
    }
    val triangles = for (tyre <- Array(0, 1); row <- 0 until rows; corner <- Array(0, 2, 3, 0, 3, 1)) yield 2 * (tyre * (rows + 1) + row) + corner
    Mesh("tracks", FlatArray.from(points), triangles)
  }

  /** squares of leaves near the surface of an ellipsoid, lit as that is */
  def crown(random: Random, count: Int, half: Pga3dVector, leaf: Double)(using Arena): Mesh = {
    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    val squares = ArraySeq.fill(count) {
      val outwards = direction()
      val center = Pga3dVector(outwards.x * half.x, outwards.y * half.y, outwards.z * half.z) * Math.sqrt(random.between(0.4, 1.0))
      val along = direction() * leaf
      val across = Pga3dVector.crossRightHanded(along, direction()).normalizedByNorm * leaf
      (outwards, ArraySeq(center - along - across, center + along - across, center + along + across, center - along + across))
    }
    Mesh("crown",
      positions = FlatArray.from(squares.flatMap(_._2.map(_.toPointUnsafe))),
      triangles = Array.tabulate(count)(square => Array(0, 1, 2, 0, 2, 3).map(4 * square + _)).flatten,
      uvs = FlatArray.from(ArraySeq.fill(count)(ArraySeq(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten),
      normals = FlatArray.from(squares.flatMap((outwards, _) => ArraySeq.fill(4)(outwards))))
  }

  /** a twig on nothing */
  def leaves(using Arena): Texture = {
    val image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics.nn
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    val random = new Random(5)
    for (i <- 0 until 26) {
      val turned = graphics.create.nn match { case plane: java.awt.Graphics2D => plane }
      turned.translate(random.between(45, 211), random.between(45, 211))
      turned.rotate(random.nextDouble() * 2 * Math.PI)
      turned.setColor(new Color(70 + random.nextInt(40), 105 + random.nextInt(50), 35 + random.nextInt(20)))
      turned.fillOval(-36, -13, 72, 26)
    }
    new Texture(RawImage("leaves", 256, 256)((x, y) => image.getRGB(x, y)), Wrap.Clamp, Wrap.Clamp, smooth = true)
  }

  /** patches of the brightness of a ground, 8 metres and less */
  def ground(name: String, color: Color, contrast: Int)(using Arena): Texture = {
    val side = 512
    val random = new Random(9)
    val waves = ArraySeq.fill(60) {
      (1 + random.nextInt(24), 1 + random.nextInt(24), random.nextDouble() * 2 * Math.PI)
    }
    val image = RawImage(name, side, side) { (x, y) =>
      val wave = waves.map((u, v, phase) => Math.sin(2 * Math.PI * (u * x + v * y) / side + phase) / Math.sqrt(u + v)).sum / 4
      val more = (contrast * (wave + random.nextGaussian() * 0.25)).toInt

      def of(channel: Int): Int = Math.clamp(channel + more, 0, 255)

      0xff << 24 | of(color.getRed) << 16 | of(color.getGreen) << 8 | of(color.getBlue)
    }
    new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true)
  }
}
