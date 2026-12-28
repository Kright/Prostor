package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundVoice}

/** A tyre that is computed, by how it rolls and slips.
 *
 * @param seed another one for each, or their noises are one */
final class TyreVoice(first: TyreSound = TyreSound(), seed: Long) extends SoundVoice(controls = 13) {
  /** m/s, of the wheel over the ground, forth or back */
  var rolling = 0.0
  /** of the rubber over the ground, as [[TyreSound.slipFull]] is counted; of one along the wheel and one across it take `Math.hypot` */
  var slip = 0.0
  /** 1 for what it bears of a car that stands, 0 in the air */
  var load = 1.0
  /** times as high a squeal: a worn or a cold tyre, one with more air */
  var tone = 1.0
  var road: RoadSound = RoadSound.asphalt

  private var told = first
  private val change = new MachineChange(new TyreMachine(first, seed), outputs)

  def sound: TyreSound = told

  /** while it plays, too: heard after 21 ms and by a fade of 21 more */
  def sound_=(next: TyreSound): Unit = if (next != told) {
    told = next
    change.asked = new TyreMachine(next, seed)
  }

  def write(row: Array[Double]): Unit = {
    row(0) = Told.within(Math.abs(rolling), 0, 300)
    row(1) = Told.within(slip, 0, 1000)
    row(2) = Told.within(load, 0, 2)
    row(3) = Told.within(tone, 0.1, 10)
    row(4) = road.squeal
    row(5) = road.hum
    row(6) = road.knocks
    row(7) = road.stone
    row(8) = road.swish
    row(9) = road.swishHertz
    row(10) = road.bumps
    row(11) = road.rub
    row(12) = road.unevenness
  }

  def render(block: SoundBlock): Unit = change.render(block)
}
