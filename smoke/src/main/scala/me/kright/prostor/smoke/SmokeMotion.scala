package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.flatarray.FlatView.*

import scala.collection.mutable.ArrayBuffer

/** Smoke without a picture: sources, bodies, the air, and what comes of them as the time goes.
 *
 * A source takes a step 30 times a second, half of them at once and the other half between, and goes on evenly from one step to the next. So what is there at a moment does not
 * depend on how the time to it was cut, and it costs half of what a step for each frame does. */
private[smoke] final class SmokeMotion(var mostPuffs: Int) {
  val air = new SmokeAir
  val sources: ArrayBuffer[SmokeSource] = ArrayBuffer[SmokeSource]()

  /** s since the start */
  var time = 0.0
  /** of the next step */
  private var tick = 1L
  private var made = 0
  private val mover = new PuffMover(air)

  def source(kind: SmokeKind): SmokeSource = {
    val source = new SmokeSource(kind, seed = made)
    source.steppedAt = lastTurnOf(source)
    made += 1
    sources += source
    source
  }

  def body(box: Pga3dAABB, cabin: Pga3dAABB | Null = null): SmokeBody = {
    val body = new SmokeBody(box, cabin)
    air.bodies += body
    body
  }

  def size: Int = {
    var sum = 0
    for (i <- FastRange(sources.length)) sum += sources(i).puffs.size
    sum
  }

  def advance(seconds: Double): Unit = {
    if (!(seconds >= 0 && seconds < Double.PositiveInfinity)) throw new IllegalArgumentException(s"time goes on by 0 s or more, not by $seconds")
    dropBodies()
    val started = time
    val end = started + seconds
    while (secondsOf(tick) <= end) {
      val at = secondsOf(tick)
      bear(started, seconds, at)
      air.goTo(at, SmokeMotion.pause, share = (at - started) / seconds)
      step(at)
      time = at
      tick += 1
    }
    bear(started, seconds, end)
    time = end
    for (i <- FastRange(sources.length)) sources(i).arrive()
    for (i <- FastRange(air.bodies.length)) air.bodies(i).arrive()
    dropSources()
  }

  def reset(): Unit = {
    time = 0
    tick = 1
    air.reset()
    for (i <- FastRange(sources.length)) {
      sources(i).reset()
      sources(i).steppedAt = lastTurnOf(sources(i))
    }
  }

  private def bear(started: Double, seconds: Double, until: Double): Unit = {
    var room = mostPuffs - size
    for (i <- FastRange(sources.length)) room -= sources(i).bear(started, seconds, from = time, until, room)
  }

  private def step(at: Double): Unit = {
    val crowded = size.toDouble / mostPuffs
    for (i <- FastRange(sources.length)) {
      if (isTurnOf(sources(i), tick)) {
        mover.step(sources(i).puffs, sources(i).kind, passed = 2 * SmokeMotion.pause, crowded)
        sources(i).steppedAt = at
      }
    }
  }

  /** those that are closed, before the air feels them once more */
  private def dropBodies(): Unit = FastRange.cfor(air.bodies.length - 1, _ >= 0, _ - 1)(i => if (air.bodies(i).isClosed) air.bodies.remove(i))

  /** those that are closed and have nothing left of what they gave */
  private def dropSources(): Unit = {
    FastRange.cfor(sources.length - 1, _ >= 0, _ - 1)(i => if (sources(i).isClosed && sources(i).puffs.size == 0) sources.remove(i))
  }

  private def isTurnOf(source: SmokeSource, tick: Long): Boolean = ((tick & 1) == 1) == source.isOdd

  private def lastTurnOf(source: SmokeSource): Double = secondsOf(if (isTurnOf(source, tick - 1)) tick - 1 else tick - 2)

  private def secondsOf(tick: Long): Double = tick * SmokeMotion.pause
}


private object SmokeMotion {
  /** s from a step of some sources to one of the others */
  private val pause = 1.0 / 60
}
