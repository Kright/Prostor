package me.kright.prostor.scenery.houses

import me.kright.prostor.region.site.Chance

/** What is not told is drawn by lot, for one house always the same. */
final class HouseChance(id: Long) {
  private val seed = scala.util.hashing.byteswap64(id)

  /** 0 to 1
   *
   * @param question another number, another answer */
  def of(question: Int): Double = Chance.of(seed + question)

  /** as [[of]], between two bounds */
  def between(question: Int, least: Double, most: Double): Double = least + (most - least) * of(question)

  /** 0 to 255, what the shader gets */
  def number: Int = (of(0) * 256).toInt
}
