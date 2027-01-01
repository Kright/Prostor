package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}

import java.util.concurrent.{ExecutionException, ForkJoinPool}
import java.util.stream.IntStream
import scala.reflect.ClassTag

/** Pieces of one work on several threads, their results in their order. */
private[osm] final class SideBySide(val threads: Int) extends AutoCloseable {
  private val pool = new ForkJoinPool(threads)

  def map[T: ClassTag](count: Int)(piece: Int => T): Array[T] = {
    val results = new Array[T](count)
    val all: Runnable = () => IntStream.range(0, count).nn.parallel().nn.forEach(i => results(i) = piece(i))
    try pool.submit(all).nn.get() catch {
      case e: ExecutionException => throw rootOf(e)
    }
    results
  }

  /** the pool wraps what a piece has thrown, once or more */
  private def rootOf(e: Throwable): Throwable = {
    val cause = e.getCause
    if (cause == null || e.isInstanceOf[OsmException]) e else rootOf(cause)
  }

  override def close(): Unit = pool.close()
}


private[osm] object SideBySide {
  /** two cores are left to whoever draws meanwhile; more than 16 threads made nothing faster */
  def usualThreads: Int = Math.clamp(Runtime.getRuntime.availableProcessors - 2, 1, 16)
}
