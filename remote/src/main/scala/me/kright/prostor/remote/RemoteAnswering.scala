package me.kright.prostor.remote

/** An answer that is made over several turns of the loop, which is never held up for it: a picture of the next frame, a work beside. */
trait RemoteAnswering extends AutoCloseable {
  /** Once a turn, on the thread of the loop; null while there is nothing yet. What it throws is the answer too. */
  def poll(): RemoteAnswer | Null

  /** after the answer, or when nobody waits for it any more */
  override def close(): Unit = ()
}
