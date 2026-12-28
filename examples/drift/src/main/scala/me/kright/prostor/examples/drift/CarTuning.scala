package me.kright.prostor.examples.drift

import me.kright.prostor.sound.Directivity
import me.kright.prostor.voices.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** How the car sounds, all of it.
 *
 * @param wind   silent up to 75 km/h, for below that the tyres drown it; at 100 it is 17 dB under them
 * @param echoDb how much louder walls get the car than its seat hears it, for the open car: 0 with a closed roof */
final case class CarTuning(engine: EngineSound = EngineSound.four, tyre: TyreSound = TyreSound(), gears: GearSound = GearSound.road, pipe: Directivity = Directivity.pipe, wind: WindSound = WindSound(levelDb = 78, from = 20.8, at = 37.5),
                           echoDb: Double = 6) derives CanEqual, SoundNumbers


object CarTuning {
  val engines: ArraySeq[(name: String, sound: EngineSound)] =
    ArraySeq((name = "four", sound = EngineSound.four), (name = "six", sound = EngineSound.six), (name = "eight", sound = EngineSound.eight), (name = "diesel", sound = EngineSound.diesel))

  /** The words of a command that are of it, one after another: the name of an engine, a file with lines as [[TuningRows]] copies them, one number as `engine.exhaust.silencer=1800`.
   *
   * @return and the words that are not */
  def of(words: ArraySeq[String]): (tuning: CarTuning, rest: ArraySeq[String]) = {
    val (own, rest) = words.partition(word => word.contains('=') || engines.exists(_.name == word))
    val tuning = own.foldLeft(CarTuning()) {
      case (now, s"tuning=$file") => now.changedBy(Files.readString(Path.of(file)))
      case (now, word) =>
        val named = engines.find(_.name == word)
        if (named.nonEmpty) now.copy(engine = named.get.sound) else now.changedBy(word)
    }
    (tuning = tuning, rest = rest)
  }
}
