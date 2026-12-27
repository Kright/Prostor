package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.given

import java.util.concurrent.atomic.AtomicReference

/** Notices, and does not prevent, that two threads change a scene at once. */
private[scene] final class OneWriter {
  private val inside = new AtomicReference[Thread | Null](null)
  @volatile private var doing = ""

  /** @param what the call of [[Scene]], for the message */
  inline def apply[T](what: String)(inline change: T): T = {
    val isOutermost = enter(what)
    try change finally if (isOutermost) leave()
  }

  def enter(what: String): Boolean = {
    val thread = Thread.currentThread
    if (inside.compareAndSet(null, thread)) {
      doing = what
      true
    } else {
      val other = inside.get
      if (other ne thread) refuse(what, other)
      false
    }
  }

  def leave(): Unit = inside.set(null)

  private def refuse(what: String, other: Thread | Null): Unit = {
    throw new IllegalStateException(s"the thread \"${Thread.currentThread.getName}\" calls `$what` while \"${if (other == null) "another" else other.getName}\" " +
      s"is in `$doing`: a scene is changed by one thread at a time, only `load` and `prepare` are for any")
  }
}
