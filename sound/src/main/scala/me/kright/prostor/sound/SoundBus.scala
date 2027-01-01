package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.SoundBuses

import scala.collection.immutable.ArraySeq

/** Sounds that are changed together: a volume, effects. There are 32 at most, and one that is closed gives its place back.
 *
 * @param name in [[SoundSettings.volumes]] and in [[SoundWorld.report]] */
final class SoundBus private[sound](val name: String, first: SoundBus | Null, private[sound] val all: SoundBuses) extends AutoCloseable {
  require(!name.exists(c => c.isWhitespace || c == '=') && name.nonEmpty, s"a name without spaces and =, not \"$name\"")
  require(!all.living.exists(it => it.name == name && !it.isClosed), s"there is a bus $name already")
  if (first != null) first.requireOpen()

  private var chain = ArraySeq.empty[SoundEffect]
  /** as told, closed ones too */
  private[sound] var out = first
  private var isOver = false
  private[sound] val index = all.freeIndex(name)
  /** another one for each bus of a world */
  private[sound] val run = all.add(this)
  /** closed, and the mixer has let it go */
  private[sound] var isGone = false

  def this(name: String, parent: SoundBus) = this(name, parent, parent.all)

  /** beside the volume that a player has set */
  var gain: Double = 1

  /** One after another. What comes and what goes is crossfaded, 20 ms, and an instance that stays goes on as it was. Where some go and others come, both get the same sound and their outputs are mixed. */
  def effects: ArraySeq[SoundEffect] = chain

  def effects_=(told: ArraySeq[SoundEffect]): Unit = {
    requireOpen()
    require(told.size <= SoundBus.mostEffects && told.distinctBy(System.identityHashCode).size == told.size, s"${SoundBus.mostEffects} different effects at most on $name, not ${told.size}")
    chain = told
  }

  /** the bus it goes into, null of `master` alone; another one is crossfaded, 20 ms */
  def parent: SoundBus | Null = if (out == null) null else out.nn.open

  def parent_=(to: SoundBus): Unit = {
    requireOpen()
    to.requireOpen()
    require(to.all eq all, s"a bus of this world, not ${to.name} of another")
    require(out != null, s"$name is the last before the output and goes into no other bus")
    var bus: SoundBus | Null = to
    while (bus != null) {
      require(bus ne this, if (to eq this) s"$name cannot go into itself" else s"${to.name} goes into $name already, so $name cannot go into ${to.name}")
      bus = bus.out
    }
    out = to
  }

  def isClosed: Boolean = isOver

  /** It is given back. Its effects fade and its volume goes to 1; what plays into it, sounds and other buses, goes on into its parent. Another may have its name at once, and its place some 0.1 s later. */
  def close(): Unit = {
    require(index >= SoundBuses.standing, s"$name is there as long as its world")
    isOver = true
    chain = ArraySeq.empty
  }

  /** itself, or if it is closed where its sounds go */
  private[sound] def open: SoundBus = if (isOver) out.nn.open else this

  /** the same for the mixer, which needs a while to let it go */
  private[sound] def heard: SoundBus = if (isGone) out.nn.heard else this

  private[sound] def requireOpen(): Unit = require(!isOver, s"the bus $name is closed")
}


object SoundBus {
  given CanEqual[SoundBus | Null, SoundBus | Null] = CanEqual.derived

  private[sound] inline val most = 32
  private[sound] inline val mostEffects = 8
}
