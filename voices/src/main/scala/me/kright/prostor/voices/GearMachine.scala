package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundLevel}

/** Two tones, of the pair in the gearbox that is pressed and of that of the axle. */
private[voices] final class GearMachine(sound: GearSound) extends VoiceMachine[GearMachine] {
  private val gears = sound.gears.toArray
  private val strength = SoundLevel.pascals(sound.levelDb)
  private val second = sound.overtones
  private val third = sound.overtones * sound.overtones
  /** the mean square of the wave is 1 */
  private val ofWave = Math.sqrt(2 / (1 + second * second + third * third))
  /** that is heard; another one waits until it has faded */
  private var gear = 0
  /** 0 to 1, of the change to it */
  private var share = 0.0
  /** 0 to 1, of a tooth and of a turn */
  private var tooth, axleTooth, turn, engineTurn = 0.0

  def goOnFrom(before: GearMachine): Unit = {
    gear = before.gear
    share = before.share
    tooth = before.tooth
    axleTooth = before.axleTooth
    turn = before.turn
    engineTurn = before.engineTurn
  }

  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    val told = Math.min(to(2).toInt, gears.length)
    if (share == 0) gear = told
    val before = share
    share = if (told == gear && gear != 0) Math.min(1.0, share + GearMachine.step) else Math.max(0.0, share - GearMachine.step)
    val pair = if (gear > 0) gears(gear - 1) else sound.reverse
    val (first, last) = (before * pressed(from), share * pressed(to))
    if (first == 0 && last == 0) return

    val hertz = to(0) * pair.driven
    val axleHertz = to(0) * sound.axle.driving
    val ofPair = strength * SoundLevel.gain(pair.moreDb)
    val ofAxle = strength * SoundLevel.gain(sound.axle.moreDb)
    val (pairFirst, pairSecond, pairThird) = (heard(hertz), second * heard(2 * hertz), third * heard(3 * hertz))
    val (axleFirst, axleSecond, axleThird) = (heard(axleHertz), second * heard(2 * axleHertz), third * heard(3 * axleHertz))
    val out = pascals(0)
    var i = 0
    while (i < SoundBlock.frames) {
      val at = i.toDouble / SoundBlock.frames
      val round = (from(0) + (to(0) - from(0)) * at) / SoundBlock.rate
      tooth = (tooth + round * pair.driven) % 1
      axleTooth = (axleTooth + round * sound.axle.driving) % 1
      turn = (turn + round) % 1
      engineTurn = (engineTurn + round * pair.ratio) % 1
      val ofGearbox = ofPair * (1 + sound.wavers * GearMachine.wave(engineTurn)) * tone(tooth, pairFirst, pairSecond, pairThird)
      val atWheels = ofAxle * (1 + sound.wavers * GearMachine.wave(turn)) * tone(axleTooth, axleFirst, axleSecond, axleThird)
      out(i) = ((first + (last - first) * at) * ofWave * (ofGearbox + atWheels)).toFloat
      i += 1
    }
  }

  private def pressed(row: Array[Double]): Double = row(0) * 60 / sound.fullRpm * (if (row(1) >= 0) row(1) else -row(1) * sound.coast)

  /** what is too high for the samples goes softly */
  private def heard(hertz: Double): Double = Math.clamp((18_000 - hertz) / 4000, 0.0, 1.0)

  private def tone(at: Double, first: Double, second: Double, third: Double): Double = {
    val one = GearMachine.wave(at)
    val two = 2 * one * one - 1
    first * one + second * two + third * one * (2 * two - 1)
  }
}


private object GearMachine {
  /** a block's part of a change: 21 ms until the old gear is silent, and as much until the new one is heard */
  private inline val step = 0.25

  private def wave(turn: Double): Double = Math.cos(2 * Math.PI * turn)
}
