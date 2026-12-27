package me.kright.prostor.smoke

import me.kright.gametools.flatarray.FlatMutableView.*
import me.kright.gametools.flatarray.FlatView.*
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}

/** A step of the puffs of a source: what is gone, who gives itself to its neighbours, where each goes until the next step. */
private[smoke] final class PuffMover(air: SmokeAir) {
  private val flow = new AirFlow
  private val place = new MutableVector
  /** m²/s, of each puff */
  private var gains = new Array[Double](256)

  /** @param passed  s since the last step of these puffs, and until the next one
   * @param crowded how many puffs there are of those there may be, 0 to 1: near 1 they give themselves to each other sooner */
  def step(puffs: Puffs, kind: SmokeKind, passed: Double, crowded: Double): Unit = {
    settle(puffs, passed)
    if (gains.length < puffs.size) gains = new Array[Double](puffs.all.size)
    share(puffs, kind, passed, crowded)
    for (i <- FastRange(puffs.size)) move(puffs, i, kind, passed)
  }

  /** what was foreseen has come; what nobody sees is dropped */
  private def settle(puffs: Puffs, passed: Double): Unit = {
    val all = puffs.all
    var kept = 0
    for (i <- FastRange(puffs.size)) {
      val puff = all(i).after(passed)
      if (puff.depth > PuffMover.leastDepth) {
        all(kept) = puff
        kept += 1
      }
    }
    puffs.size = kept
  }

  /** A puff whose neighbours on the trail cover its place without it gives them all it has, evenly, the longer the older it is. */
  private def share(puffs: Puffs, kind: SmokeKind, passed: Double, crowded: Double): Unit = {
    val all = puffs.all
    val press = Math.max(crowded - 0.5, 0)
    val overlap = PuffMover.overlap * (1 + 4 * press)
    for (i <- FastRange(puffs.size)) {
      val puff = all(i)
      val lost = 1 - Math.exp(-3 * puff.age * puff.age * passed / (kind.life * kind.life * kind.life))
      gains(i) = -puff.amount * lost / passed
    }
    FastRange.cfor(1, _ < puffs.size - 1, _ + 1) { i =>
      val puff = all(i)
      var whole = puff.whole
      if (whole == 0 && puff.age > 0.35) {
        val last = all(i - 1)
        val next = all(i + 1)
        if (last.whole == 0 && next.whole == 0 && (next.center - last.center).norm < overlap * Math.min(last.radius, next.radius)) {
          whole = puff.amount
          all(i) = puff.copy(whole = whole)
        }
      }
      if (whole > 0) {
        val part = Math.min(puff.amount / passed + gains(i), whole / (0.5 + 0.25 * puff.age))
        var a = i - 1
        while (a > 0 && all(a).whole > 0) a -= 1
        var b = i + 1
        while (b < puffs.size - 1 && all(b).whole > 0) b += 1
        gains(i) -= part
        gains(a) += part / 2
        gains(b) += part / 2
      }
    }
  }

  private def move(puffs: Puffs, i: Int, kind: SmokeKind, passed: Double): Unit = {
    val puff = puffs.all(i)
    val x = puff.center.x
    val y = puff.center.y
    val z = puff.center.z
    val stir = 1 + 1.3 * Math.exp(-puff.age / 1.2)
    air.fill(flow, x, y, z, height = y - air.ground.heightAt(x, z), stir * kind.turbulence)
    flow.y += kind.rise * puff.heat * (1 - Math.exp(-puff.age / 0.8))

    // a puff goes over to the air as it takes that air in
    val follow = 1 - Math.exp(-Math.min(passed, puff.age) / (0.1 + 0.22 * puff.radius))
    val aside = Pga3dVector(flow.x, flow.y, flow.z) - puff.velocity
    val velocity = puff.velocity + aside * follow
    val growth = kind.spread / Math.max(puff.radius, 0.3) + 0.07 * Math.min(aside.norm * (1 - follow), 6) + 0.1 * stir
    val freeY = y + velocity.y * passed
    place.set(x + velocity.x * passed, freeY, z + velocity.z * passed)
    air.keepOut(place, later = passed, puff.radius + growth * passed)
    val motion = Pga3dVector(place.x - x, place.y - y, place.z - z) / passed
    val isHeldUp = place.y > freeY && velocity.y < 0
    // half of a half: the curl is twice the speed it turns with, and a rotor takes half the angle
    val turning = Pga3dRotor(0, -flow.curlZ, flow.curlY, -flow.curlX).geometric(puff.rotor) * 0.25
    puffs.all(i) = puff.copy(
      velocity = Pga3dVector(velocity.x, if (isHeldUp) 0 else velocity.y, velocity.z),
      motion = motion, growth = growth, gain = gains(i), turning = turning,
      heat = puff.heat * Math.exp(-0.9 * passed / Math.max(puff.radius, 0.2)))
  }
}


private object PuffMover {
  private val leastDepth = 0.002
  /** in radii: how near to each other the neighbours of a puff are to cover its place */
  private val overlap = 0.62
}
