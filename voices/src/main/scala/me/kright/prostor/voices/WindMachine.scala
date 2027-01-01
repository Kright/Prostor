package me.kright.prostor.voices

import me.kright.prostor.sound.SoundLevel

/** Two noises, for one alone would sit in the middle of the head. */
private[voices] final class WindMachine(sound: WindSound, seed: Long) extends VoiceMachine[WindMachine] {
  private val sides = Array.tabulate(2)(i => new WindSide(sound, seed + 11 + i))
  /** as loud with any shares */
  private val strength = SoundLevel.pascals(sound.levelDb) / Math.sqrt(sound.buffeting * sound.buffeting + WindSide.rush * WindSide.rush + Math.pow(sound.hiss * WindSide.hissAt(sound.at), 2))

  def goOnFrom(before: WindMachine): Unit = ()

  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    val (first, last) = (strength * growth(from(0)), strength * growth(to(0)))
    if (first == 0 && last == 0) return

    sides(0).render(pascals(0), first, last, to(0))
    sides(1).render(pascals(1), first, last, to(0))
  }

  private def growth(speed: Double): Double = if (speed <= sound.from) 0 else Math.pow((speed - sound.from) / (sound.at - sound.from), sound.power)
}
