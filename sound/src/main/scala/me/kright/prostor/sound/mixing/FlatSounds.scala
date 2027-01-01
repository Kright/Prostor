package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{FlatSound, SoundBlock}

import scala.collection.mutable.ArrayBuffer

/** The loop's side of sounds without a place: each has a slot for as long as it lasts, and one that finds none waits. */
private[sound] final class FlatSounds {
  val sounds = new ArrayBuffer[FlatSound]
  private val heard = new Array[FlatSound | Null](SoundTable.flats)
  private val runs = new Array[Int](SoundTable.flats)
  private val ages = new Array[Long](SoundTable.flats)

  def forgetMixer(): Unit = for (i <- 0 until SoundTable.flats) {
    val sound = heard(i)
    if (sound != null) sound.slot = -1
    heard(i) = null
    runs(i) = 0
  }

  def next(dt: Double, tables: SoundTables | Null): Unit = {
    if (tables != null) takeBack(tables)
    var i = 0
    while (i < sounds.size) {
      val sound = sounds(i)
      if (sound.slot < 0) {
        val clip = sound.clip
        if (clip != null && !sound.isLooped && sound.age >= clip.left.length) sound.isStopped = true
        if (tables != null && !sound.isStopped) begin(sound)
      }
      if (sound.isStopped && sound.slot < 0) {
        sound.end()
        sounds.remove(i)
      } else {
        // a stream waits for a mixer
        if (sound.slot < 0 && sound.clip != null && !sound.isHeld) sound.age += dt * SoundBlock.rate
        i += 1
      }
    }
  }

  def write(table: SoundTable): Unit = {
    var i = 0
    while (i < SoundTable.flats) {
      val sound = heard(i)
      table.flats(i) = sound
      table.flatRuns(i) = if (sound == null) 0 else runs(i)
      if (sound != null) {
        table.flatGains(i) = Samples.gain(sound.gain)
        table.flatAges(i) = ages(i)
        table.flatBuses(i) = sound.bus.heard.index
        table.isFlatLeaving(i) = sound.isStopped
        table.isFlatHeld(i) = sound.isHeld
      }
      i += 1
    }
  }

  private def takeBack(tables: SoundTables): Unit = {
    var i = 0
    while (i < SoundTable.flats) {
      val sound = heard(i)
      if (sound != null && tables.flatsDone.get(i) == runs(i)) {
        sound.isStopped = true
        sound.slot = -1
        heard(i) = null
      }
      i += 1
    }
  }

  private def begin(sound: FlatSound): Unit = {
    var i = 0
    while (i < SoundTable.flats && heard(i) != null) i += 1
    if (i == SoundTable.flats) return
    heard(i) = sound
    sound.slot = i
    runs(i) += 1
    ages(i) = sound.age.toLong
  }
}
