package me.kright.prostor.engine

import java.util.concurrent.locks.LockSupport

/** How long the system waits for a program with a window. It asks when the window is clicked, let go or closed, only a turn of the loop answers, and after some
 * 5 s without an answer the user is offered to end the program. A loop that has not turned for `patience` is told of, with the place it is at.
 *
 * @param loop     its thread
 * @param tell     called on a thread of the watch
 * @param patience in seconds */
final class LoopWatch(title: String, loop: Thread, tell: String => Unit, patience: Double = 1.0) extends AutoCloseable {
  private val patienceNs = (patience * 1e9).toLong
  @volatile private var answeredNs = 0L
  @volatile private var isAwake, isClosed = false
  private var longestNs = 0L
  private val watcher = Thread.ofPlatform().daemon().name(s"$title/watch").start(() => watch())

  /** The most seconds between two answers since the window was first seen, or since [[reset]]. The thread of the loop. */
  def longest: Double = longestNs / 1e9

  def reset(): Unit = longestNs = 0L

  /** a turn of the loop has taken the events; from the first call on the next is waited for */
  def answered(): Unit = {
    val now = System.nanoTime()
    if (isAwake) longestNs = Math.max(longestNs, now - answeredNs)
    answeredNs = now
    isAwake = true
  }

  override def close(): Unit = {
    isClosed = true
    LockSupport.unpark(watcher)
  }

  private def watch(): Unit = {
    var isTold = false
    var toldNs = 0L
    while (!isClosed) {
      val last = answeredNs
      val leftNs = last + patienceNs - System.nanoTime()
      if (!isAwake || (isTold && last == toldNs)) LockSupport.parkNanos(patienceNs)
      else if (leftNs > 0) LockSupport.parkNanos(leftNs)
      else {
        isTold = true
        toldNs = last
        tell(s"$title: no turn of its loop for $patience s, and after some 5 s the system offers the user to end it. Give long work to `app.work`. Now it is at\n${LoopWatch.placeOf(loop)}")
      }
    }
  }
}


object LoopWatch {
  private val libraries = Seq("scala.", "org.lwjgl.", "imgui.", "me.kright.gametools.", "me.kright.arrayview.", "me.kright.prostor.")

  /** where a loop is: the innermost calls, and that of the program's own below them, which a deep recursion of the engine would hide */
  private[prostor] def placeOf(loop: Thread): String = {
    val calls = loop.getStackTrace.filterNot(_.getModuleName != null)
    // a program may lie among the packages of the engine, as its examples do: it is what the thread began with
    val program = calls.lastOption.map(at => packageOf(at.getClassName))
    val own = calls.indexWhere(at => program.contains(packageOf(at.getClassName)) || !libraries.exists(at.getClassName.startsWith))
    (calls.take(8).map(at => s"  $at") ++ (if (own >= 8) Seq("  …", s"  ${calls(own)}") else Nil)).mkString("\n")
  }

  private def packageOf(name: String): String = name.take(name.lastIndexOf('.') + 1)

  given CanEqual[LoopWatch | Null, Null] = CanEqual.derived
}
