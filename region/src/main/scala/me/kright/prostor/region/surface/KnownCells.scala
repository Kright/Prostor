package me.kright.prostor.region.surface

import me.kright.prostor.model.{CellRange, WorldCell}

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReferenceArray
import scala.collection.mutable.ArrayBuffer

/** The cells of a region that somebody asks for, each made once and let go when there are others and nobody has asked for it for some seconds. Any thread asks, without garbage.
 *
 * @param most     that are held, unless more are asked for all the time
 * @param executor makes them; null: who asks first does
 * @param seconds  a clock */
private[region] final class KnownCells(range: CellRange, most: Int, executor: Executor | Null, seconds: () => Double = () => System.nanoTime * 1e-9)(make: WorldCell => KnownCell) {
  private val all = new AtomicReferenceArray[CellReading | Null](range.columns * range.rows)
  /** those of [[all]] that are not null, with their numbers there */
  private val held = ArrayBuffer.empty[(number: Int, reading: CellReading)]
  /** goes on by a step when a cell is made, but not within [[KnownCells.rest]] */
  @volatile private var clock = 1
  private var ticked = seconds()

  /** null beyond the region and for one that nobody has asked for */
  def get(ix: Int, iz: Int): CellReading | Null = if (!contains(ix, iz)) null else all.get(numberOf(ix, iz))

  /** null beyond the region */
  def ask(ix: Int, iz: Int): CellReading | Null = if (!contains(ix, iz)) null else {
    val known = all.get(numberOf(ix, iz))
    if (known == null) begin(ix, iz) else {
      // seldom written, for many threads read it
      val now = clock
      if (known.asked != now) known.asked = now
      known
    }
  }

  def heldCells: ArrayBuffer[CellReading] = synchronized(held.map(_.reading))

  private def contains(ix: Int, iz: Int): Boolean = ix >= range.firstX && ix <= range.lastX && iz >= range.firstZ && iz <= range.lastZ

  private def numberOf(ix: Int, iz: Int): Int = (iz - range.firstZ) * range.columns + ix - range.firstX

  private def begin(ix: Int, iz: Int): CellReading = {
    val number = numberOf(ix, iz)
    val (reading, isNew) = synchronized {
      val before = all.get(number)
      if (before != null) (before, false) else {
        if (seconds() - ticked > KnownCells.rest) {
          ticked = seconds()
          clock += 1
        }
        val made = new CellReading(() => make(WorldCell(ix, iz, range.side)))
        made.asked = clock
        all.set(number, made)
        held += ((number, made))
        letGo()
        (made, true)
      }
    }
    if (isNew) if (executor == null) reading.run() else executor.execute(reading)
    reading
  }

  /** Those that were asked for since the step before the last one stay, however many there are: else two that need more than [[most]] would take them from each other for ever. */
  private def letGo(): Unit = if (held.length > most) {
    val old = held.filter(one => one.reading.asked < clock - 1 && one.reading.isDone).sortBy(_.reading.asked).take(held.length - most)
    for (one <- old) all.set(one.number, null)
    held --= old
  }
}


private[region] object KnownCells {
  /** seconds */
  val rest: Double = 5
}
