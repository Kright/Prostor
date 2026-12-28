package me.kright.prostor.voices

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.sound.Directivity

import scala.collection.immutable.ArraySeq

/** How an engine of four strokes sounds. Its firings are its tone, what its pipes ring at its colour.
 *
 * @param firings    by cylinder, its place in two turns of the shaft, 0 to 1: [[EngineSound.even]], [[EngineSound.inOrder]], or angles / 4π
 * @param attack     seconds in which a valve lets the gas out under full load: the shorter the brighter. With a closed throttle it takes a millisecond more
 * @param hum        the low tone of the strokes under the rest, most of what an idle has
 * @param unevenness from one firing to the next, under full load, a share
 * @param stumble    how much more of it an idle has
 * @param wander     of the revolutions about what they are told to be, a share
 * @param idleRpm    in a minute, and `limitRpm`: between them it goes from an idle's unevenness to none, and at the limit it has its levels
 * @param idleLiftDb by its flow alone an engine that idles is some 40 dB quieter than at its limit; so much it is lifted, less and less up to `cruiseRpm` */
final case class EngineSound(firings: ArraySeq[Double] = ArraySeq(0.0, 0.2525, 0.4995, 0.752),
                             exhaust: DuctSound = DuctSound.exhaust, intake: DuctSound = DuctSound.intake, block: BlockSound = BlockSound(), body: BodySound = BodySound(),
                             attack: Double = 0.0004, hum: Double = 1, unevenness: Double = 0.02, stumble: Double = 0.05, wander: Double = 0.004,
                             idleRpm: Double = 850, limitRpm: Double = 7500, idleLiftDb: Double = 11.04, cruiseRpm: Double = 2700) derives CanEqual, SoundNumbers {
  require(firings.nonEmpty && firings.size <= EngineSound.mostCylinders && firings.forall(firing => firing >= 0 && firing < 1), s"1 to ${EngineSound.mostCylinders} cylinders, each with a place from 0 to 1, not $firings")
  require(attack > 0 && attack <= 0.02 && hum >= 0 && hum <= 100 && unevenness >= 0 && stumble >= 0 && unevenness + stumble <= 1 && wander >= 0 && wander <= 0.05,
    s"an attack up to 0.02 s, a hum of 0 to 100, unevenness and stumble up to 1 together, a wander up to 0.05, not $attack, $hum, $unevenness, $stumble, $wander")
  require(idleRpm > 0 && idleRpm < cruiseRpm && cruiseRpm <= limitRpm && limitRpm <= EngineSound.mostRpm && idleLiftDb >= 0 && idleLiftDb <= 60, s"an idle, a cruise and a limit one over the other, and a lift of 0 to 60 dB, not $idleRpm, $cruiseRpm, $limitRpm, $idleLiftDb")

  /** the outputs of its voice that are heard outside, for [[VoiceSources]]
   *
   * @param bonnet of the intake and the block, in the axes of the body
   * @param pipe   of the exhaust, which blows back */
  def places(bonnet: Pga3dPoint, exhaustEnd: Pga3dPoint, pipe: Directivity = Directivity.pipe): ArraySeq[VoicePlace] =
    ArraySeq(VoicePlace(EngineVoice.intake, bonnet, intake.levelDb), VoicePlace(EngineVoice.exhaust, exhaustEnd, exhaust.levelDb, pipe, ahead = Pga3dVector(0, 0, -1)), VoicePlace(EngineVoice.block, bonnet, block.levelDb)).filter(_.levelDb > Double.NegativeInfinity)

  /** what is heard of the body it shakes, by who sits in it: for sources of their own, with a short `reach` and without an echo. None if it is not heard */
  def bodyPlaces(floor: Pga3dPoint): ArraySeq[VoicePlace] = ArraySeq(VoicePlace(EngineVoice.body, floor, body.levelDb)).filter(_.levelDb > Double.NegativeInfinity)

  /** measured once for a value, by a quarter of a second of it */
  private[voices] lazy val gains: ArraySeq[Double] =
    VoiceLevels.gains(new EngineMachine(this, seed = 0, gains = EngineSound.unmeasured, shares = null), Array(limitRpm / 60, 1, 1), ArraySeq(intake.levelDb, exhaust.levelDb, block.levelDb, body.levelDb))
}


object EngineSound {
  inline val mostCylinders = 32
  private[voices] inline val mostRpm = 30_000.0
  private val unmeasured = ArraySeq.fill(4)(1.0)

  /** cylinders at even distances, numbered as they fire */
  def even(cylinders: Int): ArraySeq[Double] = ArraySeq.tabulate(cylinders)(_.toDouble / cylinders)

  /** at even distances, by the order that is told of an engine: `inOrder(1, 3, 4, 2)` */
  def inOrder(cylinders: Int*): ArraySeq[Double] = {
    require(cylinders.sorted == (1 to cylinders.size), s"each cylinder from 1 to ${cylinders.size} once, not ${cylinders.mkString(", ")}")
    ArraySeq.tabulate(cylinders.size)(i => cylinders.indexOf(i + 1).toDouble / cylinders.size)
  }

  /** four in a row, of a light sports car */
  val four: EngineSound = EngineSound()

  /** six in a row: evener, smoother, its tone half as high again */
  val six: EngineSound = EngineSound(
    firings = inOrder(1, 5, 3, 6, 2, 4),
    exhaust = DuctSound.exhaust.copy(strengths = ArraySeq(1.0, 0.94, 1.07, 0.96, 1.05, 0.98), silencer = 2600, noise = 0.6, closed = 0.25, pipes = ArraySeq.fill(6)(0.0),
      rings = ArraySeq(RingSound(120, 1.1, 0.8), RingSound(240, 0.8), RingSound(480, 0.7, 0.95), RingSound(960, 0.8, 0.6), RingSound(1800, 1.1, 0.35), RingSound(3000, 1.2, 0.2))),
    intake = DuctSound.intake.copy(strengths = ArraySeq(1.0, 1.06, 0.93, 1.04, 0.97, 1.0)),
    unevenness = 0.012, stumble = 0.03, wander = 0.003, idleRpm = 700, limitRpm = 7000, idleLiftDb = 11, cruiseRpm = 2600)

  /** Eight in a V with a cross for a shaft: its firings are even, but not those of each bank, and one pipe is nearer than the other. That is its burble, at one and a half and two and a half of its turns. */
  val eight: EngineSound = EngineSound(
    firings = inOrder(1, 8, 4, 3, 6, 5, 7, 2),
    exhaust = DuctSound.exhaust.copy(strengths = ArraySeq(1.2, 0.72, 1.12, 0.66, 1.25, 0.75, 1.15, 0.7), silencer = 1700, noise = 0.7, closed = 0.35, pipes = ArraySeq.fill(8)(0.0),
      rings = ArraySeq(RingSound(58, 1.2, 1.2), RingSound(115, 1.0), RingSound(230, 0.9, 0.8), RingSound(450, 0.9, 0.45), RingSound(900, 1.1, 0.25), RingSound(1900, 1.2, 0.12))),
    intake = DuctSound.intake.copy(levelDb = 95, strengths = ArraySeq(1.1, 0.9, 1.05, 0.95)),
    attack = 0.0007, hum = 0.3, unevenness = 0.03, stumble = 0.09, wander = 0.004, idleRpm = 650, limitRpm = 6200, idleLiftDb = 10, cruiseRpm = 2500)

  /** four of a diesel: it knocks, most of all with no load, has no throttle that would hush it, and turns slowly */
  val diesel: EngineSound = EngineSound(
    firings = inOrder(1, 3, 4, 2),
    exhaust = DuctSound.exhaust.copy(levelDb = 96, strengths = ArraySeq(1.0, 0.9, 1.08, 0.95), silencer = 1100, noise = 0.6, closed = 0.6),
    intake = DuctSound.intake.copy(levelDb = 88, closed = 1, silencer = 1500),
    block = BlockSound(levelDb = 93, valves = 0.3, knock = 1, silencer = 4000),
    attack = 0.0010, hum = 0.8, unevenness = 0.03, stumble = 0.04, wander = 0.003, idleRpm = 800, limitRpm = 4600, idleLiftDb = 10, cruiseRpm = 2000)
}
