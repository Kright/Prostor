package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundVoice}

/** The whine of a gearbox and an axle, computed by how fast they turn and how hard they are pressed. */
final class GearVoice(first: GearSound = GearSound.road) extends SoundVoice(controls = 3) {
  /** in a minute, of the shaft from the gearbox to the axle: it turns with the wheels, `axle.ratio` times for each of theirs. Forth or back */
  var rpm = 0.0
  /** 1 for all that the engine can pull with, 0 when nothing presses the teeth, below 0 when the car drives the engine */
  var load = 0.0
  /** 1 for the first one, 0 for none, in which all is silent, -1 for the way back */
  var gear = 0

  private var told = first
  private val change = new MachineChange(new GearMachine(first), outputs)

  def sound: GearSound = told

  /** while it plays, too: heard after 21 ms and by a fade of 21 more */
  def sound_=(next: GearSound): Unit = if (next != told) {
    told = next
    change.asked = new GearMachine(next)
  }

  def write(row: Array[Double]): Unit = {
    row(0) = Told.within(Math.abs(rpm), 0, GearSound.mostRpm) / 60
    row(1) = if (load.isNaN) 0 else Told.within(load, -1, 1)
    row(2) = gear
  }

  def render(block: SoundBlock): Unit = change.render(block)
}
