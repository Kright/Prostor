package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBus

import java.util.concurrent.atomic.{AtomicInteger, AtomicIntegerArray}

/** The way from the loop to one mixer and back. Three tables: one is written, one is read and the newest that is whole waits; nobody waits for the other.
 *
 * @param isRecorded its time is that of the samples, told by [[recorded]]; else that of the computer */
private[sound] final class SoundTables(val isRecorded: Boolean) {
  private val all = Array.fill(3)(new SoundTable)
  /** the one that waits, and [[SoundTables.isFresh]] until it is taken */
  private val waiting = new AtomicInteger(1)
  private var reading = 2

  var recorded = 0.0
  /** the loop's */
  var written = 0

  /** the run that has faded or has been told to when it had not begun: the slot is the loop's again */
  val sourcesDone = new AtomicIntegerArray(SoundTable.sources)
  /** the run whose clip has been heard to the end */
  val voicesEnded = new AtomicIntegerArray(SoundTable.sources)
  val flatsDone = new AtomicIntegerArray(SoundTable.flats)
  /** the run that is closed and changes nothing any more */
  val busesDone = new AtomicIntegerArray(SoundBus.most)

  /** seconds */
  def now: Double = if (isRecorded) recorded else System.nanoTime() * 1e-9

  def toWrite: SoundTable = all(written)

  def publish(): Unit = written = waiting.getAndSet(written | SoundTables.isFresh) & 3

  /** by the mixer: the newest, which is its own until the next call */
  def newest(): SoundTable = {
    if ((waiting.get & SoundTables.isFresh) != 0) reading = waiting.getAndSet(reading) & 3
    all(reading)
  }
}


private[sound] object SoundTables {
  private inline val isFresh = 4
}
