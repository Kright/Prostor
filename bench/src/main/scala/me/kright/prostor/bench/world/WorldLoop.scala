package me.kright.prostor.bench.world

import me.kright.prostor.bench.given
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Displays
import me.kright.prostor.vulkan.*

import java.lang.management.ManagementFactory
import java.util.concurrent.locks.LockSupport
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** A program that goes a [[WorldRun]] in real time before a display that is not there: a turn begins with a refresh, as it does where the window makes it wait
 * for an image, and one that is late waits for the next.
 *
 * @param isSpoilt with a sleep of the loop and a copy of the card, 30 ms each, that a judge has to see */
final class WorldLoop(app: ProstorApp, map: WorldMap, holder: WorldHolder, displays: Displays, hz: Double, isSpoilt: Boolean) {
  import app.given
  private val collectors = ManagementFactory.getGarbageCollectorMXBeans.asScala.toArray
  private var spoiling: VulkanBuffer[Int] | Null = null

  /** Till all at its beginning is there, and what is compiled on the way too. */
  def settle(run: WorldRun, mostSeconds: Double): Unit = {
    if (isSpoilt) {
      spoiling = new VulkanBuffer[Int]("bench/spoiling", 64 << 20)
      // the first use of new memory takes 0.2 s by itself
      app.device.queue.run("bench/spoiling")(spoil).await()
    }
    val end = System.nanoTime() + (mostSeconds * 1e9).toLong
    var calm = 0
    while (calm < 240 && System.nanoTime() < end) {
      app.nextFrame()
      look(run, 0)
      LockSupport.parkNanos(4_000_000)
      calm = if (holder.isSettled) calm + 1 else 0
    }
    app.device.queue.flush().await()
    System.gc()
  }

  /** @return its frames, and the memory over its time */
  def go(run: WorldRun): (verdict: RunVerdict, memory: ArraySeq[MemorySample]) = {
    val trace = new FrameTrace(room = (run.seconds * hz).toInt + 8)
    val refreshes = new Refreshes(hz, startNs = System.nanoTime() + 50_000_000)
    val firstNumber = app.frames.history.openNumber
    var told = 0L
    var jumpedAt = Double.PositiveInfinity
    var isOver = false
    var refresh = 0L
    val watch = new CardWatch(trace)
    try while (!isOver) {
      awaitTill(refreshes.beginNs(refresh))
      val frame = trace.count
      val begun = System.nanoTime()
      val seconds = (refreshes.beginNs(refresh) - refreshes.startNs) / 1e9
      val collectedMs = collected()
      trace.begunNs(frame) = begun

      app.nextFrame()
      if (isSpoilt && frame == WorldLoop.spoiltByCpu) Thread.sleep(30)
      val afterNext = System.nanoTime()
      val viewpoint = app.look(run.pose(map, seconds), displays).copy(forecast = run.forecast(map, seconds))
      holder.follow(viewpoint)
      val afterFollow = System.nanoTime()
      app.draw(viewpoint)(list => if (isSpoilt && frame == WorldLoop.spoiltByCard) spoil(list))
      val end = System.nanoTime()

      trace.nextNs(frame) = afterNext - begun
      trace.followNs(frame) = afterFollow - afterNext
      trace.drawNs(frame) = end - afterFollow
      trace.collectorMs(frame) = (collected() - collectedMs).toInt
      trace.missing(frame) = missing(run, seconds)
      trace.count += 1
      watch.watch(frame, app.frames.history.ticketBefore(1))
      told = tell(trace, firstNumber, told)
      if (run.settles && seconds > 5.5 && trace.missing(frame) == 0 && holder.isSettled) jumpedAt = Math.min(jumpedAt, seconds)
      isOver = trace.count == trace.room || seconds >= run.seconds || seconds > jumpedAt + 2
      refresh = Math.max(refresh + 1, refreshes.from(System.nanoTime()))
    } finally {
      app.device.queue.flush().await()
      watch.close()
      if (spoiling != null) spoiling.nn.close()
    }
    tell(trace, firstNumber, told)
    (new RunVerdict(trace, refreshes), watch.memory)
  }

  private def look(run: WorldRun, seconds: Double): Unit = {
    val viewpoint = app.look(run.pose(map, seconds), displays)
    holder.follow(viewpoint)
    app.draw(viewpoint)
  }

  private def missing(run: WorldRun, seconds: Double): Int = {
    val eye = run.place(map, seconds)
    var count = 0
    for (tile <- map.tiles) if (tile.distanceTo(eye) < WorldLoop.near && !holder.isThere(tile)) count += 1
    count
  }

  /** what the GPU is done with since the last call, which gave the number of the last such frame */
  private def tell(trace: FrameTrace, firstNumber: Long, told: Long): Long = {
    val history = app.frames.history
    var last = told
    for (i <- 0 until history.length) {
      val number = history(i).number
      if (number > told && number >= firstNumber && number - firstNumber < trace.count) {
        trace.add((number - firstNumber).toInt, history(i))
        last = number
      }
    }
    last
  }

  private def collected(): Long = {
    var sum = 0L
    for (collector <- collectors) sum += Math.max(0, collector.getCollectionTime)
    sum
  }

  private def spoil(list: VulkanCommandList): Unit = {
    val buffer = spoiling.nn
    val half = buffer.count / 2
    for (_ <- 0 until 70) list.copy(buffer.slice(0, half), buffer.slice(half, half))
  }

  /** to some 10 µs */
  private def awaitTill(timeNs: Long): Unit = {
    var left = timeNs - System.nanoTime()
    while (left > 0) {
      if (left > 200_000) LockSupport.parkNanos(left - 150_000) else Thread.onSpinWait()
      left = timeNs - System.nanoTime()
    }
  }
}


object WorldLoop {
  /** metres from the eye within which a tile that is not there is late */
  inline val near = 500.0
  private inline val spoiltByCpu = 300
  private inline val spoiltByCard = 450
}
