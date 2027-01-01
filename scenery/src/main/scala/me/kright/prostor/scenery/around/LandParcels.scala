package me.kright.prostor.scenery.around

import me.kright.prostor.nature.Noise

/** The pattern of fields: strips side by side, all of a village one way, and the next village another. By numbers alone, without an end. For one thread: [[at]] leaves its answer in the fields. */
final class LandParcels {
  /** of the parcel */
  var seed = 0
  /** metres to its nearest border */
  var toBorder = 0.0
  /** metres across its strips, from its border: for the tracks of a tractor */
  var across = 0.0

  def at(x: Double, z: Double): Unit = {
    // roads and hedges are no rulers
    val bentX = x + 22 * Noise.value(x / 310, z / 310)
    val bentZ = z + 22 * Noise.value(x / 290 + 9, z / 290)
    val village = LandParcels.villageOf(bentX, bentZ)
    val angle = LandParcels.share(village, 1) * Math.PI
    val (sin, cos) = (Math.sin(angle), Math.cos(angle))
    val along = bentX * cos + bentZ * sin
    val aside = bentZ * cos - bentX * sin

    val length = 380 + 420 * LandParcels.share(village, 2)
    val row = Math.floor(along / length).toInt
    val width = 90 + 210 * LandParcels.share(LandParcels.hash(village, row), 3)
    val strip = Math.floor(aside / width).toInt
    // some are two that belong together
    val isPaired = LandParcels.share(LandParcels.hash(row, Math.floorDiv(strip, 2)), 4) < 0.35
    seed = LandParcels.hash(LandParcels.hash(village, row), if (isPaired) Math.floorDiv(strip, 2) + 7919 else strip)
    across = aside - strip * width
    val endwise = Math.min(along - row * length, (row + 1) * length - along)
    val sidewise = if (!isPaired) Math.min(across, width - across) else if (Math.floorMod(strip, 2) == 0) across else width - across
    toBorder = Math.min(endwise, sidewise)
  }
}


object LandParcels {
  /** metres */
  private inline val villages = 1700.0

  /** the nearest of points strewn over the land, one a square */
  private def villageOf(x: Double, z: Double): Int = {
    val (column, row) = (Math.floor(x / villages).toInt, Math.floor(z / villages).toInt)
    var least = Double.PositiveInfinity
    var found = 0
    var i = 0
    while (i < 9) {
      val (atColumn, atRow) = (column + i % 3 - 1, row + i / 3 - 1)
      val number = hash(atColumn, atRow)
      val dx = (atColumn + share(number, 5)) * villages - x
      val dz = (atRow + share(number, 6)) * villages - z
      val far = dx * dx + dz * dz
      if (far < least) {
        least = far
        found = number
      }
      i += 1
    }
    found
  }

  def hash(a: Int, b: Int): Int = {
    var h = a * 0x9E3779B1 + b * 0x85EBCA77
    h = (h ^ (h >>> 15)) * 0xC2B2AE3D
    h = (h ^ (h >>> 13)) * 0x27D4EB2F
    h ^ (h >>> 16)
  }

  /** 0 to 1 by a seed, another one for each `number` */
  def share(seed: Int, number: Int): Double = (hash(seed, number) & 0xffffff) / 16777216.0
}
