package me.kright.prostor.sound

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.sound.mixing.DelayRing

/** A thing in the world that sounds: [[SoundWorld.add]], [[SoundWorld.play]]. All of it is the loop's.
 *
 * @param place   where it is in this frame. Its speed is told by nobody: it is the change of the place
 * @param levelDb how loud it is at most, by what one far from it reckons back to a metre: by this it is chosen, a voice itself says its pascals
 * @param output  of the voice
 * @param bus     `outside` of the world, if null
 * @param radius  metres: nearer than this it grows no louder, and is heard from all around
 * @param reach   metres: from here on it is silent. 900 m of it cost half a megabyte while it is heard, twice as many twice as much
 * @param hasEcho whether walls throw it back: not what is at the ears alone, as the wind at a helmet */
final class SoundSource(val voice: SoundVoice,
                        var place: Pga3dPoint,
                        val levelDb: Double,
                        val output: Int = 0,
                        val bus: SoundBus | Null = null,
                        val radius: Double = 0.3,
                        val reach: Double = 500,
                        val hasEcho: Boolean = true) {
  require(output >= 0 && output < voice.outputs, s"an output from 0 to ${voice.outputs - 1}, not $output")
  require(radius > 0 && radius < reach && reach <= 20_000, s"a radius over 0 m and a reach beyond it, 20 km at most, not $radius and $reach")

  var gain: Double = 1
  /** it rides with the listener, as the engine of their own car: no way through the air, so no delay, no Doppler effect, no shadow */
  var isCarried: Boolean = false

  /** louder on one side: how much, and which, in the world, of any length and told as `place` is */
  var directivity: Directivity = Directivity.none
  var ahead: Pga3dVector = Pga3dVector(0, 0, 1)

  /** how much louder walls get it than it is heard, as the car whose seat, behind its body, one listens from: what comes back came from outside. Nothing where `hasEcho` is false */
  var echoDb: Double = 0

  /** The share of its power that gets past what stands between it and the listener. A [[SoundSpace]] writes it, for the choice of who is heard and for [[SoundWorld.explain]]. */
  @volatile var passing: Double = 1
  /** what stands there, by its name */
  @volatile var behind: String | Null = null

  private var isOver = false
  private[sound] var isAdded = false
  /** as of the last frame */
  private[sound] var wasCarried = false
  private[sound] var isStopped = false
  private[sound] val power = Math.pow(10, levelDb / 10)
  private[sound] var slot = -1
  private[sound] var isLeaving = false
  private[sound] var ring: DelayRing | Null = null
  /** as the last frame told: metres, and metres a second */
  private[sound] var x, y, z, alongX, alongY, alongZ = 0.0
  /** one long, or none, and its change a second */
  private[sound] var aheadX, aheadY, aheadZ, turnX, turnY, turnZ = 0.0
  /** the share of its power that goes to the listener by its [[directivity]] */
  private[sound] var towards = 1.0
  /** 0 of a new one, 1 when a place is known, 2 when a speed is */
  private[sound] var known = 0
  private[sound] var jumps = 0
  /** squared, without its gain and [[power]] */
  private[sound] var distanceSquare = 0.0

  /** it fades in 20 ms; what is on its way to the ears stops too */
  def stop(): Unit = isStopped = true

  /** it has been stopped, or its clip has been heard to the end */
  def hasEnded: Boolean = isOver

  private[sound] def end(): Unit = isOver = true
}
