package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.given

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** One resource for equal keys: made for the first who takes it, closed with the last who gives it back. Any thread; who takes what
 * another thread is making waits until it is made. */
final class SharedResources[K, V <: AutoCloseable] {
  private val uses = mutable.LinkedHashMap[K, SharedUse[V]]()

  /** @param make is called if nobody has it */
  def take(key: K)(make: => V): V = {
    val use = synchronized {
      val found = uses.getOrElseUpdate(key, new SharedUse[V])
      found.users += 1
      found
    }
    try use.synchronized {
      val ready = use.value
      if (ready != null) ready
      else {
        val made = make
        use.value = made
        made
      }
    } catch {
      case e: Throwable =>
        leave(key)
        throw e
    }
  }

  def give(key: K): Unit = {
    val last = leave(key)
    if (last != null) last.close()
  }

  /** how often it was taken and not given back */
  def usersOf(key: K): Int = synchronized(uses.get(key).fold(0)(_.users))

  /** those that are made */
  def values: ArraySeq[V] = synchronized(uses.valuesIterator.flatMap(use => Option(use.value)).to(ArraySeq.untagged))

  /** @return what nobody uses any more */
  private def leave(key: K): V | Null = synchronized {
    val use = uses.getOrElse(key, throw new IllegalStateException(s"$key is given back and nobody has taken it"))
    use.users -= 1
    if (use.users > 0) null
    else {
      uses.remove(key)
      use.value
    }
  }
}
