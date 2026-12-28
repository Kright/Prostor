package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundVoice}

/** A propeller that is computed, by its turns: an [[EngineVoice]] beside it is heard on its own. */
final class PropellerVoice(first: PropellerSound = PropellerSound(), seed: Long = 0) extends SoundVoice(controls = 3) {
  /** in a minute, of the propeller itself behind its gears */
  var rpm = 0.0
  /** 0 to 1: how hard it pulls */
  var load = 0.0
  /** 1 for who sees it from its side, where it is loudest, 0 from ahead or behind */
  var aside = 1.0

  private var told = first
  private val change = new MachineChange(new PropellerMachine(first, 100 * seed, first.gain), outputs)

  def sound: PropellerSound = told

  /** while it plays, too: heard after 21 ms and by a fade of 21 more */
  def sound_=(next: PropellerSound): Unit = if (next != told) {
    told = next
    change.asked = new PropellerMachine(next, 100 * seed, next.gain)
  }

  def write(row: Array[Double]): Unit = {
    row(0) = Told.within(rpm, 0, 60_000) / 60
    row(1) = Told.within(load, 0, 2)
    row(2) = Told.within(aside, 0, 1)
  }

  def render(block: SoundBlock): Unit = change.render(block)
}
