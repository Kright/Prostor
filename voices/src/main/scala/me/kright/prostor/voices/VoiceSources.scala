package me.kright.prostor.voices

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.sound.{SoundBus, SoundSource, SoundVoice, SoundWorld}

import scala.collection.immutable.ArraySeq

/** The sources of a voice on a body that moves: of an engine in a car, of the wind at a head, of any voice of a game.
 *
 * @param bus    `outside` of the world, if null; the others are those of [[me.kright.prostor.sound.SoundSource]] */
final class VoiceSources(world: SoundWorld, val voice: SoundVoice, val places: ArraySeq[VoicePlace], bus: SoundBus | Null = null, radius: Double = 0.3, reach: Double = 900, hasEcho: Boolean = true) {
  /** in the order of `places` */
  val sources: ArraySeq[SoundSource] = places.map { place =>
    val source = new SoundSource(voice, Pga3dPoint(0, 0, 0), place.levelDb, place.output, bus, radius, reach, hasEcho)
    source.directivity = place.directivity
    world.add(source)
  }

  /** Once a frame, before `next` of the world.
   *
   * @param pose      of the body, in the axes of the engine
   * @param isCarried whether it rides with who listens: [[me.kright.prostor.sound.SoundSource.isCarried]]
   * @param echoDb    how much louder walls get it than who listens: [[me.kright.prostor.sound.SoundSource.echoDb]] */
  def follow(pose: Pga3dMotor, isCarried: Boolean = false, echoDb: Double = 0): Unit = {
    var i = 0
    while (i < sources.length) {
      sources(i).place = pose.sandwich(places(i).at).toPoint
      sources(i).ahead = pose.sandwich(places(i).ahead)
      sources(i).isCarried = isCarried
      sources(i).echoDb = echoDb
      i += 1
    }
  }

  /** for good, fading in 20 ms */
  def stop(): Unit = sources.foreach(_.stop())
}
