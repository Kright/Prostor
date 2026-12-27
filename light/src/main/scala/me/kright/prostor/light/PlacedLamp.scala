package me.kright.prostor.light

import me.kright.prostor.light.lamp.SoughtNode
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.scene.SceneNode

/** A lamp of a [[Lighting]], or a lamp at each place of a forest. What is changed here is seen in the next list; of a mass of lamps later, see [[Lighting]].
 *
 * @param sought        it shines along +z of it; null for one that stands by itself
 * @param shinesThrough what casts no shadow in its light, with all below it; null for nothing
 * @param lens          the material of what glows, when other meshes of the node emit too; null for all that emit */
final class PlacedLamp private[light](private[light] val sought: SoughtNode | Null, startLamp: Lamp, startPlace: Placement,
                                      val shinesThrough: SceneNode | Null, val lens: String | Null) extends AutoCloseable {
  private var itsLamp = startLamp
  private var itsPlace = startPlace
  private var itsFactor = 1.0
  /** by stand, null while all are 1 */
  private var ofStands: Array[Double] | Null = null
  private var isOpen = true
  private var itsScale = 1.0

  /** false: it shines through all, in precise boxes too, and costs no map. For what nobody sees the shadows of: rear lamps of a pack of cars, a glow of a dashboard. */
  var castsShadow = true

  /** its number and those of the next stands, -1 while its node is not there */
  private[light] var first = -1
  private[light] var count = 0
  /** something here is not as the grid has it */
  private[light] var isChanged = true
  /** [[SceneNode.moves]] by which its places are known */
  private[light] var moves = -1L
  private[light] var isSeen = false
  /** a frame: till then what has changed of it is looked after */
  private[light] var restlessTill = 0
  /** what it goes with, null until that is there */
  private[light] var at: SceneNode | Null = null
  /** what glows, where the node is not scaled */
  private[light] var glowing: SeenArea = SeenArea.none

  /** what shines, and by which colour */
  def lamp: Lamp = itsLamp

  def lamp_=(lamp: Lamp): Unit = {
    itsLamp = lamp
    isChanged = true
  }

  /** of its light, 0 when it is out: then it costs nothing after a second */
  def factor: Double = itsFactor

  def factor_=(factor: Double): Unit = {
    PlacedLamp.requireFactor(factor)
    if (factor != itsFactor) {
      itsFactor = factor
      isChanged = true
    }
  }

  /** a factor more for the lamp at one of the places of its node */
  def dim(stand: Int, factor: Double): Unit = {
    PlacedLamp.requireFactor(factor)
    if (stand < 0) throw new IllegalArgumentException(s"the lamp $stand of $this: they count from 0")
    var known = ofStands
    if (known == null || stand >= known.length) {
      val more = Array.fill(Math.max(count, stand + 1))(1.0)
      if (known != null) System.arraycopy(known, 0, more, 0, known.length)
      known = more
      ofStands = more
    }
    if (known(stand) != factor) {
      known(stand) = factor
      isChanged = true
    }
  }

  /** Of the side that the common map of such a lamp has: 2 for the headlamps of the player, 0.25 for a lamp in a yard. By powers of two, from 64 texels to `LampShadows.side`. */
  def mapScale: Double = itsScale

  def mapScale_=(scale: Double): Unit = {
    if (!(scale >= 1.0 / 32 && scale <= 32)) throw new IllegalArgumentException(s"the map of a lamp is to have $scale of its side: from 1 / 32 to 32")
    itsScale = scale
  }

  /** of one that stands by itself */
  def place: Placement = itsPlace

  def place_=(place: Placement): Unit = {
    if (sought != null) throw new IllegalStateException(s"$this goes with its node, it is moved by `Scene.move`")
    itsPlace = place
    isChanged = true
  }

  /** It is gone from the next list on; again does nothing. */
  override def close(): Unit = isOpen = false

  /** by a program, or since there is no such node or it has left the scene */
  def isClosed: Boolean = !isOpen

  /** its node is there, or it needs none */
  def isThere: Boolean = first >= 0

  override def toString: String = if (sought == null) s"a lamp at ${itsPlace.pose.origin}" else sought.toString

  /** the light that it gives now, of all it can */
  private[light] def factorOf(stand: Int): Double = if (isSeen) dimmed(stand) else 0

  /** as if it was seen */
  private[light] def dimmed(stand: Int): Double = {
    val known = ofStands
    if (known == null || stand >= known.length) itsFactor else itsFactor * known(stand)
  }
}


private object PlacedLamp {
  private def requireFactor(factor: Double): Unit = {
    if (!(factor >= 0 && factor <= Float.MaxValue)) throw new IllegalArgumentException(s"a lamp is to give $factor times its light")
  }
}
