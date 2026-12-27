package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.light.{LampGrid, LampVolume, given}

import java.util.concurrent.atomic.AtomicReference
import java.util.{Arrays, BitSet}

/** Changes of lamps, and the grid that they are put into on another thread, which nobody else touches meanwhile. Used again and again: a [[run]] that comes
 * late does nothing, or what was begun after it. */
private[light] final class LampGridTask extends Runnable {
  private val state = new AtomicReference(LampGridTaskState.Idle)
  private var grid: LampGrid | Null = null
  private var viewpoint = Pga3dPoint(0, 0, 0)
  private var numbers = new Array[Int](64)
  private var lamps = 0
  private val changes = FlatBuffer[LampVolume]()
  private var failure: Throwable | Null = null

  def isIdle: Boolean = state.get == LampGridTaskState.Idle

  def isDone: Boolean = state.get == LampGridTaskState.Done

  /** of lamps, by the last [[begin]] */
  def count: Int = lamps

  def numberOf(i: Int): Int = numbers(i)

  /** the next [[run]] does it
   *
   * @param changed is read here alone, as `volumes` */
  def begin(grid: LampGrid, changed: BitSet, volumes: FlatBuffer[LampVolume], viewpoint: Pga3dPoint): Unit = {
    this.grid = grid
    this.viewpoint = viewpoint
    lamps = 0
    var number = changed.nextSetBit(0)
    while (number >= 0) {
      if (lamps == numbers.length) numbers = Arrays.copyOf(numbers, 2 * lamps)
      if (lamps == changes.size) changes += LampVolume.none
      numbers(lamps) = number
      changes(lamps) = volumes(number)
      lamps += 1
      number = changed.nextSetBit(number + 1)
    }
    state.set(LampGridTaskState.Waiting)
  }

  /** of one that is done: throws what has gone wrong in it */
  def end(): Unit = {
    state.set(LampGridTaskState.Idle)
    val why = failure
    failure = null
    if (why != null) throw why
  }

  override def run(): Unit = if (state.compareAndSet(LampGridTaskState.Waiting, LampGridTaskState.Running)) {
    try {
      val into = grid.nn
      for (i <- FastRange(lamps)) into.put(numbers(i), changes(i))
      into.update(viewpoint)
    } catch {
      case e: Throwable => failure = e
    }
    state.set(LampGridTaskState.Done)
  }
}


private enum LampGridTaskState derives CanEqual {
  case Idle, Waiting, Running, Done
}
