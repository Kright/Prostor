package me.kright.prostor.examples.drift

import me.kright.prostor.sound.Directivity
import me.kright.prostor.voices.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** How the car sounds, all of it.
 *
 * @param sillsDb what the body takes of the tyres on their way to the open seat: walls get them without it */
final case class CarTuning(engine: EngineSound = EngineSound.four, tyre: TyreSound = TyreSound(), gears: GearSound = GearSound.road, pipe: Directivity = Directivity.pipe, wind: WindSound = WindSound(),
                           sillsDb: Double = 15.7) derives CanEqual, SoundNumbers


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
