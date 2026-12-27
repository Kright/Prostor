package me.kright.prostor.remote

import scala.util.control.NonFatal

/** One question on its way: who has asked waits on a thread of its own, the loop answers. */
private[remote] final class RemoteQuestion(val tool: RemoteTool, arguments: RemoteArguments) {
  private var isTaken, isGivenUp = false
  private var reply: RemoteReply | Null = null
  /** of the loop alone */
  private var answering: RemoteAnswering | Null = null

  /** A turn of the loop; it never throws what a tool has thrown.
   *
   * @return whether there is nothing more to do for it */
  def turn(): Boolean = {
    if (take()) {
      val reply = try {
        val begun = answering
        val going = if (begun != null) begun else tool.answer(arguments)
        answering = going
        val answer = going.poll()
        if (answer == null) null else RemoteReply(answer, isError = false)
      } catch {
        case NonFatal(e) => RemoteQuestion.refusalOf(tool, e)
      }
      reply != null && end(reply)
    } else end(null)
  }

  /** for the thread that has asked
   *
   * @return null if it was not begun in this time, and never will be */
  def awaitBegin(ns: Long): Boolean = await(ns)(isTaken || reply != null)

  /** @return null if there is none in this time, and none will be */
  def awaitReply(ns: Long): RemoteReply | Null = {
    await(ns)(reply != null)
    reply
  }

  def end(reply: RemoteReply | Null): Boolean = {
    val going = answering
    answering = null
    val failure = try {
      if (going != null) going.close()
      null
    } catch {
      case NonFatal(e) => RemoteQuestion.refusalOf(tool, e)
    }
    synchronized {
      this.reply = if (failure == null) reply else failure
      notifyAll()
    }
    true
  }

  /** @return whether somebody waits still */
  private def take(): Boolean = synchronized {
    if (!isGivenUp && !isTaken) {
      isTaken = true
      notifyAll()
    }
    !isGivenUp
  }

  private def await(ns: Long)(isThere: => Boolean): Boolean = synchronized {
    val until = System.nanoTime() + ns
    var left = ns
    while (!isThere && left > 0) {
      wait(left / 1_000_000 + 1)
      left = until - System.nanoTime()
    }
    if (!isThere) isGivenUp = true
    isThere
  }
}


private[remote] object RemoteQuestion {
  private def refusalOf(tool: RemoteTool, e: Throwable): RemoteReply = {
    val text = e match {
      case _: IllegalArgumentException | _: IllegalStateException | _: NoSuchElementException => String.valueOf(e.getMessage).nn
      case _ => s"${tool.name} has failed, which is a fault of the tool and not of the question: $e\n${e.getStackTrace.take(6).map(at => s"  $at").mkString("\n")}"
    }
    RemoteReply(RemoteAnswer(text), isError = true)
  }
}
