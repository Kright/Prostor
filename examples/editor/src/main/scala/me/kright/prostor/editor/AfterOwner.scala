package me.kright.prostor.editor

import me.kright.prostor.remote.{RemoteAnswer, RemoteAnswering}

/** What an agent wants done, once the owner has nothing in hand: a drag, a menu, a number that is typed goes on as if nobody were there, and `work` is of the scene after it.
 *
 * @param inHand    what the owner is at, null for nothing
 * @param patienceS seconds until it is given up, with nothing done
 * @param work      is begun once */
private[editor] final class AfterOwner(inHand: () => String | Null, patienceS: Double, work: () => RemoteAnswering) extends RemoteAnswering {
  private val began = System.nanoTime
  private var going: RemoteAnswering | Null = null

  override def poll(): RemoteAnswer | Null = {
    if (going == null) {
      val what = inHand()
      if (what == null) going = work()
      else if (System.nanoTime - began > patienceS * 1e9) {
        throw new IllegalStateException(s"Nothing is changed: the owner $what, and a change would tear it from their hand. Ask again in a while, or ask them to end it")
      }
    }
    val begun = going
    if (begun == null) null else begun.poll()
  }

  override def close(): Unit = {
    val begun = going
    if (begun != null) begun.close()
  }
}
