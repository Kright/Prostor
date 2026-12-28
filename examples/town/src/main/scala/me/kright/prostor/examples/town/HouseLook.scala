package me.kright.prostor.examples.town

import me.kright.prostor.model.LinearColor

import scala.collection.immutable.ArraySeq
import scala.util.Random

enum RoofKind derives CanEqual {
  case Ridge, Mansard, Gable, SteppedGable
}

/** What is over a window: nothing but its frame, a ledge, a small gable on the first floor. */
enum WindowHead derives CanEqual {
  case Plain, Ledge, Pediment, Arch
}

/** @param floors   over the ground floor
 * @param storey   metres of one of them
 * @param bay      metres of a wall for each window
 * @param hasJoints whether the ground floor looks like large stones
 * @param shutters null for none */
final case class HouseLook(floors: Int, ground: Double, storey: Double, bay: Double, wall: LinearColor, trim: LinearColor, roof: RoofKind, tiles: LinearColor, heads: WindowHead,
                           hasJoints: Boolean, shutters: LinearColor | Null, hasShops: Boolean, hasFlowers: Boolean) derives CanEqual {
  /** metres to the eaves */
  def height: Double = ground + floors * storey + 0.5
}


object HouseLook {
  private def picked[T](of: ArraySeq[T])(using random: Random): T = of(random.nextInt(of.size))

  /** plasters that go together: ochres, yellows and roses, with a green or a blue among them */
  private val walls = ArraySeq(
    0xe2c481, 0xd3a56f, 0xe4d5b3, 0xc89478, 0xd6ada0, 0xb7bfa5, 0xece4d2, 0xb87663, 0xaeb8bd, 0xdebb90, 0xd4c6b2, 0xc4a87a).map(color)
  private val pale = ArraySeq(0xece2cb, 0xe3d3b1, 0xd9cfc0, 0xe8dcc0, 0xcfc8ba, 0xe5cfa6).map(color)
  private val tiles = ArraySeq(0x9a4b33, 0x8a4230, 0xa65a3c, 0x7c3f31).map(color)
  private val slates = ArraySeq(0x4c5157, 0x5a5a58, 0x54605c).map(color)
  private val paints = ArraySeq(0x3f5b4a, 0x5a3b2a, 0x3a4a5c, 0x6b7f6a, 0x7a2f2a).map(color)
  private val cream = color(0xf1eadb)

  def color(rgb: Int): LinearColor = LinearColor.ofSrgb((rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0)

  /** the color of doors, shops and shutters of a house */
  def paint(random: Random): LinearColor = picked(paints)(using random)

  /** of a house in a street of this kind
   *
   * @param isCorner its roof goes round, so no gable looks at the street */
  def of(street: StreetKind, isCorner: Boolean)(using random: Random): HouseLook = {
    val chance = random.nextDouble()
    val roof = {
      if (street == StreetKind.Avenue) if (chance < 0.6) RoofKind.Mansard else RoofKind.Ridge
      else if (isCorner) if (chance < 0.4) RoofKind.Mansard else RoofKind.Ridge
      else if (chance < 0.2) RoofKind.SteppedGable
      else if (chance < 0.42) RoofKind.Gable
      else if (chance < 0.62) RoofKind.Mansard
      else RoofKind.Ridge
    }
    val isGrand = street == StreetKind.Avenue || street == StreetKind.Main && random.nextBoolean()
    HouseLook(
      floors = street match {
        case StreetKind.Lane => 1 + random.nextInt(2)
        case StreetKind.Edge => 2 + random.nextInt(2)
        case StreetKind.Main => 2 + random.nextInt(2)
        case StreetKind.Avenue => 3
      },
      ground = random.between(3.6, 4.3),
      storey = random.between(3.0, 3.5),
      bay = random.between(2.5, 3.1),
      wall = if (isGrand) picked(pale) else picked(walls),
      trim = cream,
      roof = roof,
      tiles = if (roof == RoofKind.Mansard) picked(slates) else picked(tiles),
      heads = {
        if (isGrand) picked(ArraySeq(WindowHead.Pediment, WindowHead.Ledge))
        else picked(ArraySeq(WindowHead.Plain, WindowHead.Plain, WindowHead.Ledge, WindowHead.Arch))
      },
      hasJoints = isGrand || random.nextInt(4) == 0,
      shutters = if (!isGrand && random.nextInt(5) < 2) paint(random) else null,
      hasShops = street match {
        case StreetKind.Lane => random.nextInt(4) == 0
        case StreetKind.Avenue => random.nextInt(3) == 0
        case _ => random.nextInt(5) < 4
      },
      hasFlowers = !isGrand && random.nextInt(3) == 0)
  }
}
