package me.kright.prostor.smoke

import me.kright.gametools.flatarray.FlatView.*
import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.Arrays

/** The puffs of all sources as they are now, by the distance of their near sides from an eye. */
private[smoke] final class PuffRows(motion: SmokeMotion) {
  /** for each: the bits of the distance, then its source and its number there. The floats above 0 are in the order of their bits */
  private var keys = new Array[Long](256)
  private var amount, amountLeft = 0.0
  /** by how large and dense it is seen: the smoke, the sum of its heights over the eye and that of their squares */
  private var seen, seenAbove, seenAbove2 = 0.0
  /** of the last [[gather]] */
  private var eyeX, eyeY, eyeZ, farthest, texel = 0.0

  /** as many as there are for this eye */
  var size = 0
  /** whether some of them are not white */
  var isTinted = false
  /** What the gaps of billows leave of the depth of even smoke, by the amounts of the puffs. */
  var evenness = 1.0
  /** a box around them, m in the world */
  val low, high = new MutableVector

  /** @param farthest m: up to here they fade, and those farther are left out
   *  @param texel    radians: thinner than that far away they would be there or not by where they stand between two */
  def gather(eye: Pga3dPoint, farthest: Double, texel: Double): Unit = {
    eyeX = eye.x
    eyeY = eye.y
    eyeZ = eye.z
    this.farthest = farthest
    this.texel = texel
    if (keys.length < motion.size) keys = new Array[Long](2 * motion.size)
    size = 0
    isTinted = false
    amount = 0
    amountLeft = 0
    seen = 0
    seenAbove = 0
    seenAbove2 = 0
    low.set(Double.PositiveInfinity, Double.PositiveInfinity, Double.PositiveInfinity)
    high.set(Double.NegativeInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    for (source <- FastRange(motion.sources.length)) gather(source)
    evenness = if (amount > 0) amountLeft / amount else 1
    Arrays.sort(keys, 0, size)
  }

  /** The height nearest to that of the eye where the smoke it sees is, m in the world. By the mean and the spread and not by the box: one puff that is gone does not move it. */
  def heightOfSmoke: Double = {
    if (seen == 0) return eyeY

    val mean = seenAbove / seen
    val spread = 2 * Math.sqrt(Math.max(seenAbove2 / seen - mean * mean, 0))
    eyeY + Math.clamp(0.0, mean - spread, mean + spread)
  }

  def write(list: VulkanCommandList, origin: Pga3dPoint): GpuAddress[GpuPuff] = list.write(size) { i =>
    val key = keys(i)
    val source = motion.sources((key >>> PuffRows.bits).toInt & PuffRows.lastSource)
    val puff = source.puffs.all(key.toInt & (SmokeNumbers.mostPuffs - 1))
    val passed = motion.time - source.steppedAt
    val center = puff.center + puff.motion * passed
    val metres = distanceOf(center.x, center.y, center.z)
    val own = puff.radius + puff.growth * passed
    val radius = widened(own, metres)
    val billows = seenBillows(billowsOf(source.kind, puff.age + passed), own, metres)
    GpuPuff(center - origin, radius.toFloat, puff.rotor.madd(puff.turning, passed).normalizedByNorm, puff.detail,
      (Math.max(puff.amount + puff.gain * passed, 0) * leftAt(metres) / (Puff.volume * radius * radius * radius)).toFloat,
      java.lang.Float.intBitsToFloat((key >>> 32).toInt), billows.toFloat, source.kind.fineness.toFloat, source.colorBits)
  }

  /** a trail at the tyre is cauliflower, later a veil */
  private def billowsOf(kind: SmokeKind, age: Double): Double = kind.billows * (0.55 + 0.45 * Math.exp(-age / 2.5))

  private def distanceOf(x: Double, y: Double, z: Double): Double =
    Math.sqrt((x - eyeX) * (x - eyeX) + (y - eyeY) * (y - eyeY) + (z - eyeZ) * (z - eyeZ))

  /** what it is drawn with, that far away: its amount stays */
  private def widened(radius: Double, metres: Double): Double = {
    val far = PuffRows.farShare(metres)
    if (far == 0) radius else Math.hypot(radius, PuffRows.leastTexels * texel * metres * far)
  }

  /** billows finer than two texels are gone */
  private def seenBillows(billows: Double, radius: Double, metres: Double): Double = {
    val far = PuffRows.farShare(metres)
    if (far == 0) billows else billows * (1 - far + far * Math.min(radius / (4 * texel * metres), 1))
  }

  private def leftAt(metres: Double): Double = 1 - MathUtil.smoothStep(0.8 * farthest, farthest, metres)

  private def gather(number: Int): Unit = {
    val source = motion.sources(number)
    val passed = motion.time - source.steppedAt
    for (i <- FastRange(source.puffs.size)) {
      val puff = source.puffs.all(i)
      val x = puff.center.x + puff.motion.x * passed
      val y = puff.center.y + puff.motion.y * passed
      val z = puff.center.z + puff.motion.z * passed
      val metres = distanceOf(x, y, z)
      val own = puff.radius + puff.growth * passed
      val radius = widened(own, metres)
      if (metres < farthest) {
        val nearest = Math.max(metres - radius, 0)
        isTinted ||= source.colorBits != PuffRows.white
        keys(size) = (java.lang.Float.floatToIntBits(nearest.toFloat).toLong << 32) | (number.toLong << PuffRows.bits) | i
        size += 1
        val billows = seenBillows(billowsOf(source.kind, puff.age + passed), own, metres)
        val here = Math.max(puff.amount + puff.gain * passed, 0) * leftAt(metres)
        amount += here
        amountLeft += here * Math.exp(-PuffRows.gaps * billows * billows)
        val share = here / (1 + metres * metres)
        seen += share
        seenAbove += share * (y - eyeY)
        seenAbove2 += share * (y - eyeY) * (y - eyeY)
        low.set(Math.min(low.x, x - radius), Math.min(low.y, y - radius), Math.min(low.z, z - radius))
        high.set(Math.max(high.x, x + radius), Math.max(high.y, y + radius), Math.max(high.z, z + radius))
      }
    }
  }
}


private[smoke] object PuffRows {
  /** of the number of a puff in a key */
  private val bits = Integer.numberOfTrailingZeros(SmokeNumbers.mostPuffs)
  /** measured, by the light that clouds of `tyre` and `tyreBillows` let through on a display */
  private val gaps = 0.25
  private val white = bitsOf(SmokeColor.white)

  def bitsOf(color: SmokeColor): Int = Math.round(color.r * 255).toInt | Math.round(color.g * 255).toInt << 8 | Math.round(color.b * 255).toInt << 16

  /** m: nearer than 150 a puff is drawn as it is */
  private def farShare(metres: Double): Double = MathUtil.smoothStep(150, 300, metres)

  /** of the radius of a puff: a thin trail that goes from one to the next changes by 15 % with 2, by 170 % without */
  private val leastTexels = 2.0

  private val lastSource = (1 << (32 - bits)) - 1
}
