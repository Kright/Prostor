package me.kright.prostor.voices

import me.kright.prostor.sound.{PulseShares, SoundBlock, SoundVoice}

/** An engine that is computed, by its firings. Its outputs are [[EngineVoice.intake]], [[EngineVoice.exhaust]], [[EngineVoice.block]] and [[EngineVoice.body]]: each is heard where a source of it is, [[VoiceSources]].
 *
 * @param seed another one for each engine: two of one seed that turn alike sound as one */
final class EngineVoice(first: EngineSound = EngineSound.four, seed: Long = 0) extends SoundVoice(controls = 3, outputs = 4) {
  /** in a minute; it stands under 30 */
  var rpm: Double = first.idleRpm
  /** 0 to 1, what the intake is heard by */
  var throttle = 0.0
  /** 0 to 1, what is burnt of what could be, by which the exhaust is heard: 0 when the limiter cuts */
  var load = 0.0

  private val shares = new PulseShares(EngineSound.mostCylinders)
  private var told = first
  private val change = new MachineChange(machineOf(first), outputs)

  def sound: EngineSound = told

  /** While it plays, too: heard after 21 ms and by a fade of 21 more. A new value costs the loop some milliseconds, one that has been taken before next to nothing. */
  def sound_=(next: EngineSound): Unit = if (next != told) {
    told = next
    change.asked = machineOf(next)
  }

  /** A physics that computes each firing tells how strong it was; who does not call this has the unevenness of [[sound]].
   *
   * @param cylinder from 0, as in [[EngineSound.firings]]
   * @param share    of what a firing at that load gives on the mean: 0 is a misfire */
  def fired(cylinder: Int, share: Double): Unit = shares.tell(cylinder, share)

  def write(row: Array[Double]): Unit = {
    row(0) = Told.within(rpm, 0, EngineSound.mostRpm) / 60
    row(1) = Told.within(load, 0, 1)
    row(2) = Told.within(throttle, 0, 1)
  }

  def render(block: SoundBlock): Unit = change.render(block)

  private def machineOf(sound: EngineSound): EngineMachine = new EngineMachine(sound, 100 * seed, sound.gains, shares)
}


object EngineVoice {
  /** outputs */
  inline val intake = 0
  inline val exhaust = 1
  inline val block = 2
  inline val body = 3
}
