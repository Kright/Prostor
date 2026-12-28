package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.examples.town.RoadSurface
import me.kright.prostor.sound.{SoundBlock, SoundRecording, SoundWorld}
import me.kright.prostor.voices.EngineSound
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

class CarTuningSuite extends AnyFunSuite {
  test("the words of a command that tune the car are taken one after another, and the others are left") {
    val (tuning, rest) = CarTuning.of(ArraySeq("23", "eight", "seat", "engine.exhaust.silencer=1500", "tyre.squealDb=90"))
    assert(rest == ArraySeq("23", "seat"))
    assert(tuning.engine == EngineSound.eight.withNumber("exhaust.silencer", 1500) && tuning.tyre.squealDb == 90 && tuning.wind == CarTuning().wind)
    val untuned = CarTuning.of(ArraySeq("seat"))
    assert(untuned.tuning == CarTuning() && untuned.rest == ArraySeq("seat"))
  }

  test("a file with the lines that the menu copies is the same tuning, and one that is wrong is refused by words") {
    val kept = CarTuning(engine = EngineSound.eight.copy(hum = 0.7))
    val file = Files.createTempFile("prostor", ".txt").nn
    try {
      Files.writeString(file, kept.text)
      assert(CarTuning.of(ArraySeq("eight", s"tuning=$file")).tuning == kept)
      Files.writeString(file, "engine.humm = 3")
      assert(intercept[IllegalArgumentException](CarTuning.of(ArraySeq(s"tuning=$file"))).getMessage.contains("engine.hum,"))
    } finally Files.delete(file)
  }

  test("each engine idles and is at its limiter where its own revolutions are, and is another one while the car drives") {
    val world = new SoundWorld
    val sound = new CarSound(world, new Gearbox, (_, _) => RoadSurface.Asphalt)
    val car = new SlidingCar
    val heard = SoundRecording.of(world, frames = 60 * CarTuning.engines.size, dt = 1.0 / 60) { (frame, dt) =>
      val engine = CarTuning.engines(frame / 60)
      if (frame % 60 == 0) {
        sound.tuning = sound.tuning.copy(engine = engine.sound)
        assert(sound.tuning.engine == engine.sound)
      }
      sound.gearbox.step(0, 0, dt)
      sound.follow(car, car.pose(1), Pga3dMotor.id, DriftView.behind, dt)
    }
    /** how strong a tone is in the last seven tenths of a second */
    def strength(second: Int, hertz: Double): Double = {
      val n = SoundBlock.rate * 7 / 10
      val from = (second + 1) * SoundBlock.rate - n
      def share(wave: Double => Double): Double = Iterator.range(0, n).map(i => heard.left(from + i) * wave(2 * Math.PI * hertz * i / SoundBlock.rate) * (1 - Math.cos(2 * Math.PI * i / n))).sum / n
      Math.hypot(share(Math.sin), share(Math.cos))
    }
    for ((engine, i) <- CarTuning.engines.zipWithIndex) {
      val firings = engine.sound.firings.size * engine.sound.idleRpm / 120
      assert(Seq(0.75, 1.25).forall(beside => strength(i, firings) > 3 * strength(i, beside * firings)), engine.name)
    }
  }
}
