package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}

import scala.util.Random

/** puffs put where a test wants them; they stay there */
private[smoke] object TestPuffs {
  /** without billows, so that its density is the ball itself */
  val smooth: SmokeKind = SmokeKind.tyre.copy(billows = 0)

  def puff(center: Pga3dPoint, radius: Double, amount: Double, random: Random = new Random(1)): Puff = {
    Puff(center, velocity = Pga3dVector.zero, motion = Pga3dVector.zero, radius, growth = 0, amount, gain = 0,
      Pga3dRotor(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm, turning = Pga3dRotor(0, 0, 0, 0),
      age = 1, heat = 0, whole = 0, detail = Pga3dVector(random.nextDouble(), random.nextDouble(), random.nextDouble()))
  }

  def motion(kind: SmokeKind, puffs: Iterable[Puff]): SmokeMotion = {
    val motion = new SmokeMotion(4096)
    val source = motion.source(kind)
    puffs.foreach(puff => source.puffs.add(puff))
    motion
  }

  /** over a level ground, about `middle` */
  def strewn(random: Random, count: Int, middle: Pga3dPoint, wide: Double): IndexedSeq[Puff] = {
    IndexedSeq.fill(count) {
      val center = middle + Pga3dVector(random.between(-wide, wide), random.between(-0.4, 0.4), random.between(-wide, wide))
      puff(center, radius = random.between(0.15, 1.0), amount = random.between(0.1, 2.0), random)
    }
  }
}
