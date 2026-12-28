package me.kright.prostor.examples.town

import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** @param fronts side by side; one of a corner has three
 * @param corner that of them which cuts the corner, or null
 * @param shop   the number of its name among `ShopSigns`
 * @param seed   of what differs from window to window */
final case class House(look: HouseLook, fronts: ArraySeq[Wall], corner: Wall | Null, shop: Int, seed: Int) {
  /** null where nothing is sold */
  def trade: Trade | Null = if (look.hasShops) ShopSigns.shops(shop).trade else null

  /** where lamps hang before the windows of its shops */
  def shopLamps: ArraySeq[Placement] = if (!look.hasShops) ArraySeq.empty else fronts.flatMap { front =>
    val count = Math.max(1, Math.round(front.length / 5).toInt)
    ArraySeq.tabulate(count) { i =>
      val place = front.at((i + 0.5) * front.length / count, look.ground - 1, 0.55)
      Placement.at(place.x, place.y, place.z, front.yaw)
    }
  }
}


object House {
  /** metres of a front, on the mean */
  private val width = 12.0

  /** those around a block, wall to wall
   *
   * @param kinds of the street at each side */
  def around(block: Outline, kinds: ArraySeq[StreetKind])(using random: Random): ArraySeq[House] = {
    val sides = for ((corner, side) <- Wall.around(block)) yield (corner = corner, lots = cut(side))
    val first = random.nextInt(ShopSigns.shops.size)
    ArraySeq.range(0, block.size).flatMap { i =>
      val (corner, lots) = sides(i)
      val next = sides((i + 1) % block.size)
      // a house of a corner belongs to the side that ends there
      val own = if (corner == null) lots else lots.tail
      own.zipWithIndex.map { (lot, number) =>
        val turns = number == own.size - 1 && next.corner != null
        House(HouseLook.of(kinds(i), isCorner = turns),
          fronts = if (turns) ArraySeq(lot, next.corner.nn, next.lots.head) else ArraySeq(lot),
          corner = if (turns) next.corner else null,
          // neighbours have names of their own
          shop = (first + sides.take(i).map(_.lots.size).sum + number) % ShopSigns.shops.size,
          seed = random.nextInt())
      }
    }
  }

  /** at least two, since each end may belong to a corner */
  private def cut(side: Wall)(using random: Random): ArraySeq[Wall] = {
    val count = Math.max(2, Math.round(side.length / width).toInt)
    val widths = ArraySeq.fill(count)(random.between(0.7, 1.3))
    val ends = widths.scanLeft(0.0)(_ + _).map(_ * side.length / widths.sum)
    ArraySeq.tabulate(count) { i =>
      new Wall(side.at(ends(i), 0), side.at(ends(i + 1), 0),
        left = if (i == 0) side.left else WallEnd.straight,
        right = if (i == count - 1) side.right else WallEnd.straight)
    }
  }
}
