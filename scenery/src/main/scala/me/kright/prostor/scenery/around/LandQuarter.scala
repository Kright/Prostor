package me.kright.prostor.scenery.around

/** Streets along its rows of lots, two rows between two streets, and others across them.
 *
 * @param x         and z of its middle, in the world
 * @param roadAngle of the road that it lies along, NaN for none */
final class LandQuarter(val seed: Int, val x: Double, val z: Double, val town: TownKind, roadAngle: Double) {
  private val angle = if (roadAngle.isNaN) LandParcels.share(seed, 3) * Math.PI else roadAngle + (LandParcels.share(seed, 3) - 0.5) * 0.12
  private val (sin, cos) = (Math.sin(angle), Math.cos(angle))
  /** houses side by side along the streets, with yards within */
  val isClosed: Boolean = town.perHectare > 6 && town.height > 7.5 && town.height < 24
  /** blocks of flats that stand far apart */
  val isTall: Boolean = !isClosed && town.height > 11
  val homes: LandLots = {
    val area = Math.clamp(0.75 * 10_000 / Math.max(town.perHectare, 0.5), 170, if (isTall) 3200 else 850)
    val width = if (isClosed) 18 + 6 * LandParcels.share(seed, 4) else Math.clamp(Math.sqrt(area * (if (isTall) 1.4 else 0.72)), 13, 85)
    val depth = if (isClosed) (if (town.perHectare > 9) 20 else 26) + 10 * LandParcels.share(seed, 5) else Math.clamp(area / width, 17, 60)
    LandLots(width, depth, inBlock = Math.max(1, Math.rint((115 + 50 * LandParcels.share(seed, 6)) / width).toInt), street = if (isTall) 14 else 11)
  }
  val works: LandLots = LandLots(width = 85, depth = 62, inBlock = 3, street = 16)
  /** the share of lots that are built on */
  val built: Double = if (isClosed) 0.95 else Math.clamp(town.perHectare * homes.area / 10_000 / 0.75, 0.25, 0.94)

  def squareTo(atX: Double, atZ: Double): Double = (atX - x) * (atX - x) + (atZ - z) * (atZ - z)

  def along(atX: Double, atZ: Double): Double = (atX - x) * cos + (atZ - z) * sin

  def aside(atX: Double, atZ: Double): Double = (atZ - z) * cos - (atX - x) * sin

  def xOf(along: Double, aside: Double): Double = x + along * cos - aside * sin

  def zOf(along: Double, aside: Double): Double = z + along * sin + aside * cos
}


/** @param width   of a lot along its street, metres
 * @param inBlock lots from one street across to the next
 * @param street  its width with all that belongs to it */
final case class LandLots(width: Double, depth: Double, inBlock: Int, street: Double) derives CanEqual {
  /** from a street to the next, along and aside */
  val block: Double = width * inBlock + street
  val rows: Double = 2 * depth + street
  /** m² of a lot with its share of the streets */
  val area: Double = block * rows / (2 * inBlock)

  /** metres to the middle of the nearest street */
  def toStreet(along: Double, aside: Double): Double = {
    val (a, b) = (along / block, aside / rows)
    Math.min(Math.abs(a - Math.rint(a)) * block, Math.abs(b - Math.rint(b)) * rows)
  }
}
