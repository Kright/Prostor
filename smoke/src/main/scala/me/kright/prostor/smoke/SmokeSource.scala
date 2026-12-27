package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}

import java.util.Random

/** A place smoke comes from, a tyre for one. Made by `source(kind)` of a [[Smoke]]; closed, it gives no more, and what it gave lives on. */
final class SmokeSource private[smoke](val kind: SmokeKind, seed: Int) extends AutoCloseable {
  private[smoke] val puffs = new Puffs
  private[smoke] val colorBits = PuffRows.bitsOf(kind.color)
  /** the moment the puffs are known at */
  private[smoke] var steppedAt = 0.0
  private[smoke] var isClosed = false

  /** which half of the steps are its own */
  private[smoke] val isOdd = (seed & 1) == 1
  private val random = new Random(seed)
  /** whether it was told of this `advance` */
  private var isTold = false
  private var hasPlace = false
  private var before = Pga3dPoint(0, 0, 0)
  private var place = Pga3dPoint(0, 0, 0)
  private var velocity = Pga3dVector.zero
  private var amount, heat = 0.0
  /** how much of the next puff has come, 0 to 1. From a half on: a puff born at the very moment of a step would come before or after it by the last bit */
  private var ripe = 0.5
  /** m², of puffs there was no room for */
  private var owed = 0.0

  /** What it gives during the next `advance`, at the end of which it is at `at`; it goes there evenly. An `advance` without a call has no smoke of it, and the next
   * line begins anew; with `amount = 0` its place is known all the same.
   *
   * @param velocity what the smoke leaves with, m/s
   * @param amount   m²/s: the extinction made in a second. 45 of each wheel hide a car, 6 are a veil
   * @param heat     what `rise` of the kind is multiplied by */
  def emit(at: Pga3dPoint, velocity: Pga3dVector, amount: Double, heat: Double = 1): Unit = {
    if (!(amount >= 0 && amount < Double.PositiveInfinity)) throw new IllegalArgumentException(s"smoke is given in m²/s, 0 or more, not $amount")
    if (!hasPlace) before = at
    place = at
    this.velocity = velocity
    this.amount = amount
    this.heat = heat
    hasPlace = true
    isTold = true
  }

  override def close(): Unit = isClosed = true

  /** What it gives from one moment of this `advance` to another. At high speed puffs are born more often, or they would be beads on a string.
   *
   * @param started when the `advance` began
   * @param room    how many more there may be; what does not fit is in the next one
   * @return how many were born */
  private[smoke] def bear(started: Double, seconds: Double, from: Double, until: Double, room: Int): Int = {
    if (!isTold || amount == 0 || isClosed || until <= from) return 0
    val perSecond = Math.max(SmokeSource.perSecond, (place - before).norm / seconds / (SmokeSource.apart * kind.radius))
    var next = from + (1 - ripe) / perSecond
    var born = 0
    while (next <= until) {
      owed += amount / perSecond
      if (born < room) {
        add(share = (next - started) / seconds, later = next - steppedAt)
        born += 1
      }
      next += 1 / perSecond
    }
    ripe = 1 - (next - until) * perSecond
    born
  }

  /** the end of an `advance` */
  private[smoke] def arrive(): Unit = {
    before = place
    hasPlace = isTold
    isTold = false
  }

  private[smoke] def reset(): Unit = {
    puffs.clear()
    random.setSeed(seed)
    ripe = 0.5
    owed = 0
    hasPlace = false
    isTold = false
  }

  /** @param share of the way of this `advance`
   * @param later than the last step of the puffs, s */
  private def add(share: Double, later: Double): Unit = {
    val aside = Pga3dVector(0.3 * random.nextGaussian(), 0.17 * Math.abs(random.nextGaussian()), 0.3 * random.nextGaussian()) * kind.radius
    val speed = velocity.norm
    val thrown = velocity + Pga3dVector(0.18 * random.nextGaussian(), 0.14 * random.nextGaussian(), 0.18 * random.nextGaussian()) * speed
    val rotor = Pga3dRotor(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
    val extinction = owed * (0.7 + 0.6 * random.nextDouble())
    owed = 0
    puffs.add(Puff(
      center = before + (place - before) * share + aside - thrown * later, velocity = thrown, motion = thrown,
      radius = kind.radius * (0.8 + 0.4 * random.nextDouble()), growth = 0,
      amount = extinction, gain = 0,
      rotor, turning = Pga3dRotor(0, 0, 0, 0),
      age = -later, heat, whole = 0, detail = Pga3dVector(random.nextDouble(), random.nextDouble(), random.nextDouble())))
  }
}


private object SmokeSource {
  /** puffs */
  private val perSecond = 60.0
  /** the farthest two puffs may be born from each other, in their radii */
  private val apart = 1.0
}
