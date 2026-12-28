package me.kright.prostor.examples.town

import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.prostor.model.{RawImage, Texture, Wrap}

import java.lang.foreign.Arena
import java.util.stream.IntStream
import scala.util.Random

/** Pictures made by numbers, that repeat without a seam: noise, setts, slabs, tiles, asphalt. Those of a relief come in twos, colours and normals. */
object TownPictures {
  private val side = 512

  /** in red wide spots, in green smaller ones, in blue grains, 0 to 1 */
  def noise(using Arena): Texture = {
    val (wide, middle, grains) = (spots(4, 5, seed = 1), spots(16, 4, seed = 2), spots(64, 3, seed = 3))
    repeated("town noise") { (x, y) => argb(0.5 + 0.8 * wide(x, y), 0.5 + 0.8 * middle(x, y), 0.5 + 0.8 * grains(x, y)) }
  }

  /** Small stones laid in arcs, as in old streets: a picture is [[settMetres]] wide. */
  def setts(using Arena): Relief = {
    val (rows, arcs, columns) = (24, 2, 14)
    val grain = spots(64, 3, seed = 4)
    val wide = spots(3, 3, seed = 5)
    val random = new Random(8)
    val tints = Array.fill(rows, arcs * columns)((random.nextDouble(), random.nextDouble()))
    relief("setts", depth = 5) { (x, y) =>
      val arc = x.toDouble / side * arcs
      val across = 2 * (arc - Math.floor(arc)) - 1
      val row = wrapped(y.toDouble / side * rows + 0.42 * columns / 2 * (1 - across * across), rows)
      val column = (arc - Math.floor(arc)) * columns + 0.5 * (row.toInt % 2)
      val number = Math.floor(arc).toInt * columns + column.toInt % columns
      val (tone, warm) = tints(row.toInt)(number)
      val edge = 2 * Math.max(Math.abs(row - Math.floor(row) - 0.5), Math.abs(column - Math.floor(column) - 0.5))
      val stone = 1 - MathUtil.smoothStep(Math.clamp((edge - 0.62) / 0.34, 0.0, 1.0))
      val light = (0.25 + 0.75 * stone) * (0.75 + 0.35 * tone + 0.25 * grain(x, y) + 0.15 * wide(x, y))
      (height = stone * (0.8 + 0.2 * tone) + 0.08 * grain(x, y), r = light * (0.36 + 0.05 * warm), g = light * 0.36, b = light * (0.375 - 0.05 * warm))
    }
  }

  /** metres of a picture of [[setts]], [[slabs]], [[tiles]], [[asphalt]] */
  val settMetres = 2.6
  val slabMetres = 3.2
  val tileMetres = 2.4
  val asphaltMetres = 5.0

  def slabs(using Arena): Relief = {
    val rows = 6
    val grain = spots(64, 3, seed = 6)
    val wide = spots(5, 4, seed = 7)
    val random = new Random(9)
    val tints = Array.fill(rows, 4)(random.nextDouble())
    relief("slabs", depth = 1.6) { (x, y) =>
      val row = y.toDouble / side * rows
      val column = wrapped(x.toDouble / side * 4 + 0.5 * (row.toInt % 2), 4)
      val edge = Math.min(Math.min(row - Math.floor(row), Math.floor(row) + 1 - row) / rows, Math.min(column - Math.floor(column), Math.floor(column) + 1 - column) / 4)
      val stone = MathUtil.smoothStep(Math.clamp(edge / 0.006, 0.0, 1.0))
      val light = (0.45 + 0.55 * stone) * (0.48 + 0.1 * tints(row.toInt)(column.toInt) + 0.1 * grain(x, y) + 0.03 * wide(x, y))
      (height = stone + 0.05 * grain(x, y), r = light, g = light * 0.97, b = light * 0.91)
    }
  }

  /** of a roof, white: the colour is that of the vertices */
  def tiles(using Arena): Relief = {
    val (rows, columns) = (16, 14)
    val grain = spots(48, 3, seed = 10)
    val random = new Random(11)
    val tints = Array.fill(rows, columns)(random.nextDouble())
    relief("tiles", depth = 9) { (x, y) =>
      val row = y.toDouble / side * rows
      val column = wrapped(x.toDouble / side * columns + 0.5 * (row.toInt % 2), columns)
      val (down, aside) = (row - Math.floor(row), Math.abs(column - Math.floor(column) - 0.5) * 2)
      val gap = MathUtil.smoothStep(Math.clamp((aside - 0.86) / 0.1, 0.0, 1.0))
      val light = (0.62 + 0.38 * tints(row.toInt)(column.toInt)) * (0.55 + 0.45 * Math.min(1, 5 * (1 - down))) * (1 - 0.45 * gap) + 0.12 * grain(x, y)
      (height = 0.75 * down - 0.4 * gap, r = light, g = light * 0.97, b = light * 0.94)
    }
  }

  def asphalt(using Arena): Relief = {
    val grain = spots(128, 2, seed = 12)
    val wide = spots(4, 5, seed = 13)
    relief("asphalt", depth = 0.35) { (x, y) =>
      val light = 0.30 + 0.07 * grain(x, y) + 0.05 * wide(x, y)
      (height = grain(x, y), r = light, g = light, b = light * 1.03)
    }
  }

  def grass(using Arena): Texture = {
    val (grain, wide) = (spots(96, 3, seed = 14), spots(5, 5, seed = 15))
    repeated("town grass") { (x, y) =>
      val light = 1 + 0.25 * grain(x, y) + 0.12 * wide(x, y)
      argb(0.31 * light + 0.04 * wide(x, y), 0.35 * light, 0.17 * light)
    }
  }

  /** @param depth of the relief, in texels */
  private def relief(name: String, depth: Double)(at: (Int, Int) => (height: Double, r: Double, g: Double, b: Double))(using Arena): Relief = {
    val all = IntStream.range(0, side).parallel().mapToObj(y => Array.tabulate(side)(at(_, y))).toArray(new Array[Array[(height: Double, r: Double, g: Double, b: Double)]](_))

    def height(x: Int, y: Int): Double = all(Math.floorMod(y, side))(Math.floorMod(x, side)).height

    Relief(
      color = repeated(name)((x, y) => argb(all(y)(x).r, all(y)(x).g, all(y)(x).b)),
      normal = repeated(s"$name, normals") { (x, y) =>
        val (toRight, up) = (depth * (height(x - 1, y) - height(x + 1, y)) / 2, depth * (height(x, y + 1) - height(x, y - 1)) / 2)
        val length = Math.sqrt(toRight * toRight + up * up + 1)
        argb(0.5 + 0.5 * toRight / length, 0.5 + 0.5 * up / length, 0.5 + 0.5 / length)
      })
  }

  private def repeated(name: String)(at: (Int, Int) => Int)(using Arena): Texture = {
    val pixels = IntStream.range(0, side * side).parallel().map(i => at(i % side, i / side)).toArray
    new Texture(RawImage(name, side, side)((x, y) => pixels(y * side + x)), Wrap.Repeat, Wrap.Repeat, smooth = true)
  }

  /** smooth noise of about -1 to 1 for a texel
   *
   * @param cells of the largest spots in a picture, `octaves` more sizes are on them */
  private def spots(cells: Int, octaves: Int, seed: Int): (Int, Int) => Double = {
    val random = new Random(seed)
    val sizes = Array.tabulate(octaves)(i => Math.min(cells << i, side))
    val knots = sizes.map(size => Array.fill(size, size)(random.between(-1.0, 1.0)))

    def octave(i: Int, x: Double, y: Double): Double = {
      val size = sizes(i)
      val (column, row) = (x * size, y * size)
      val (x0, y0) = (column.toInt, row.toInt)
      val (u, v) = (MathUtil.smoothStep(column - x0), MathUtil.smoothStep(row - y0))
      val (upper, lower) = (knots(i)(y0 % size), knots(i)((y0 + 1) % size))
      MathUtil.interpolate(MathUtil.interpolate(upper(x0 % size), upper((x0 + 1) % size), u), MathUtil.interpolate(lower(x0 % size), lower((x0 + 1) % size), u), v)
    }

    (x, y) => {
      var sum = 0.0
      for (i <- FastRange(octaves)) sum += octave(i, x.toDouble / side, y.toDouble / side) / (1 << i)
      sum
    }
  }

  private def wrapped(x: Double, period: Int): Double = x - period * Math.floor(x / period)

  private def argb(r: Double, g: Double, b: Double): Int = {
    def of(channel: Double): Int = Math.clamp(Math.round(channel * 255), 0, 255)

    0xff << 24 | of(r) << 16 | of(g) << 8 | of(b)
  }
}
