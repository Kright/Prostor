package me.kright.prostor.sound

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Sounds that are changed together: a volume, effects. It lives as long as its world; there are 32 at most.
 *
 * @param name in [[SoundSettings.volumes]] and in [[SoundWorld.report]] */
final class SoundBus private[sound](val name: String, val parent: SoundBus | Null, private[sound] val all: ArrayBuffer[SoundBus]) {
  require(all.size < SoundBus.most, s"${SoundBus.most} buses at most, and $name is one more")
  require(!name.exists(c => c.isWhitespace || c == '=') && name.nonEmpty, s"a name without spaces and =, not \"$name\"")
  require(!all.exists(_.name == name), s"there is a bus $name already")

  private var chain = ArraySeq.empty[SoundEffect]
  private[sound] val index = all.size
  all += this

  def this(name: String, parent: SoundBus) = this(name, parent, parent.all)

  /** beside the volume that a player has set */
  var gain: Double = 1

  /** one after another; what comes and what goes is crossfaded, 20 ms */
  def effects: ArraySeq[SoundEffect] = chain

  def effects_=(told: ArraySeq[SoundEffect]): Unit = {
    require(told.size <= SoundBus.mostEffects && told.distinctBy(System.identityHashCode).size == told.size, s"${SoundBus.mostEffects} different effects at most on $name, not ${told.size}")
    chain = told
  }
}


object SoundBus {
  private[sound] inline val most = 32
  private[sound] inline val mostEffects = 8
}
