package me.kright.prostor.remote

import me.kright.prostor.engine.LoopWatch

import java.util.concurrent.{ArrayBlockingQueue, TimeUnit}

/** Questions of any threads, answered by the loop of a program: one after another, a piece of one in a turn. Who asks always gets a reply, in `beginS + answerS` at the latest.
 *
 * @param loop    whose place is told when it does not come
 * @param beginS  seconds until the loop has to take a question up
 * @param answerS seconds that an answer may take after that */
private[remote] final class RemoteQuestions(loop: Thread, beginS: Double, answerS: Double) extends AutoCloseable {
  private val waiting = new ArrayBlockingQueue[RemoteQuestion](RemoteQuestions.most)
  /** of the loop alone */
  private var current: RemoteQuestion | Null = null
  @volatile private var isEverAnswered, isClosed = false

  /** any thread but the loop's: it waits */
  def ask(tool: RemoteTool, arguments: RemoteArguments): RemoteReply = {
    val question = new RemoteQuestion(tool, arguments)
    if (!waiting.offer(question)) return RemoteReply.refusal(s"${RemoteQuestions.most} questions wait already, so this one was not taken: ask them one after another")
    // after the offer: `close` empties the queue after it has set this
    if (isClosed) return RemoteQuestions.ended

    if (!question.awaitBegin((beginS * 1e9).toLong)) {
      waiting.remove(question)
      RemoteReply.refusal(late)
    } else {
      val reply = question.awaitReply((answerS * 1e9).toLong)
      if (reply != null) reply
      else RemoteReply.refusal(s"${tool.name} has no answer after $answerS s, and was given up${if (tool.changes) ", but what it changes may be changed all the same" else ""}. A picture of the next frame does not come while the window is minimized or the program " +
        s"is still loading. The loop is at\n${LoopWatch.placeOf(loop)}")
    }
  }

  /** A turn of the loop: without a question it costs nothing.
   *
   * @param waitNs for how long to stand still if there is none */
  def turn(waitNs: Long): Unit = {
    isEverAnswered = true
    if (current == null) current = if (waitNs > 0) waiting.poll(waitNs, TimeUnit.NANOSECONDS) else waiting.poll()
    val question = current
    if (question != null && question.turn()) current = null
  }

  /** all who wait are told */
  override def close(): Unit = {
    isClosed = true
    val last = current
    current = null
    if (last != null) last.end(RemoteQuestions.ended)
    var next = waiting.poll()
    while (next != null) {
      next.end(RemoteQuestions.ended)
      next = waiting.poll()
    }
  }

  private def late: String = {
    val why = if (isEverAnswered) "it is stopped by a debugger, or something long is done in its loop, or it is slow to end"
      else "it never has since its start: it is still loading before its loop, or `remote.answer()` is not in the loop, after `app.draw`"
    s"The program has not come to its questions for $beginS s, so nothing was done: $why. Ask again. Now it is at\n${LoopWatch.placeOf(loop)}"
  }
}


private[remote] object RemoteQuestions {
  private inline val most = 16

  private def ended: RemoteReply = RemoteReply.refusal("The door is shut: the program has ended, or its owner has closed it to agents. Ask them, if you need it open.")
}
