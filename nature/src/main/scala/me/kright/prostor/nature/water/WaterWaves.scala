package me.kright.prostor.nature.water

import me.kright.gametools.mathutil.MathUtil.square

import scala.util.Random

/** Trains of waves that a wind raises: fourteen lengths, each with five ways around the compass, of which those are there that go with the wind. So a wind that turns lets
 * some of them grow and others fall, and none is swung about its zero. */
private[nature] final class WaterWaves {
  import WaterWaves.*

  /** of each: 2π by its length along x and along z, its phase at the anchor, its height; the longest first */
  val floats: Array[Float] = new Array[Float](4 * most)
  var count = 0
  /** the mean of the square of the slope of all of them, and of the ripples that are finer */
  var slopes = 0.0
  /** of the ripples alone */
  var ripples = 0.0
  /** metres over the still water to which it runs up a beach */
  var swash = 0.0

  /** @param anchorX metres in the world from which phases count: whole ones near the eye, for a float is fine only there */
  def follow(windX: Double, windZ: Double, longest: Double, seconds: Double, anchorX: Double, anchorZ: Double): Unit = {
    val speed = Math.hypot(windX, windZ)
    // of a wind that has blown for long, after Pierson and Moskowitz
    val peak = Math.min(0.83 * speed * speed + 0.5, longest)
    val strong = Math.min(speed / 4, 1)
    swash = Math.min(0.012 * peak * strong, 0.12)
    ripples = 0.0004 + 0.0008 * speed
    slopes = ripples
    count = 0
    var i = 0
    while (i < rows) {
      var sum = 0.0
      var way = 0
      while (way < ways) {
        sum += shareOf(i * ways + way, windX, windZ, speed).square
        way += 1
      }
      way = 0
      while (way < ways) {
        val train = i * ways + way
        val share = shareOf(train, windX, windZ, speed)
        val variance = ofOctave * octaves * strong * share.square / sum * Math.exp(-1.25 * (lengths(train) / peak).square)
        if (variance > 1e-7) {
          val k = 2 * Math.PI / lengths(train)
          val (kx, kz) = (k * cosines(train), k * sines(train))
          floats(4 * count) = kx.toFloat
          floats(4 * count + 1) = kz.toFloat
          floats(4 * count + 2) = ((kx * anchorX + kz * anchorZ - Math.sqrt(gravity * k) * seconds) % (2 * Math.PI)).toFloat
          floats(4 * count + 3) = (Math.sqrt(2 * variance) / k).toFloat
          slopes += variance
          count += 1
        }
        way += 1
      }
      i += 1
    }
  }

  private def shareOf(train: Int, windX: Double, windZ: Double, speed: Double): Double =
    Math.max((windX * cosines(train) + windZ * sines(train)) / speed - narrow, 0)
}


private[nature] object WaterWaves {
  /** of each length two or three go with the wind */
  inline val most = 42
  private inline val ways = 5
  /** the cosine to the wind from which on a train is there */
  private inline val narrow = 0.3
  private inline val gravity = 9.81
  /** the square of slopes between a length and its half, whatever the length: the saturated part of a sea */
  private inline val ofOctave = 0.0021
  private inline val rows = 14
  private val ratio = 1.57
  private val octaves = Math.log(ratio) / Math.log(2)
  private val random = new Random(3)
  /** none is a multiple of another; those of one row are all longer than those of the next */
  private val lengths = Array.tabulate(rows * ways)(i => 46.0 / Math.pow(ratio, i / ways) * random.between(0.8, 1.2))
  private val turns = Array.tabulate(rows * ways)(i => 2 * Math.PI / ways * (i % ways + random.between(-0.3, 0.3)) + 2.4 * (i / ways))
  private val cosines = turns.map(Math.cos)
  private val sines = turns.map(Math.sin)
}
