package me.kright.prostor.voices

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.sound.{Directivity, SoundBus, SoundRecording, SoundWorld}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class VoiceSourcesSuite extends AnyFunSuite {
  private def at(x: Double, z: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, 0, z)).toMotor

  test("each output is where its place is on the body, and rides with it when told") {
    val world = new SoundWorld
    val car = new CarSources(world)
    assert(car.sources.flatMap(_.sources).size == 3 + 1 + 1 + 4)
    car.follow(at(100, 50), isCarried = true)
    val engine = car.sources.head.sources
    assert(engine.map(_.output) == ArraySeq(EngineVoice.intake, EngineVoice.exhaust, EngineVoice.block))
    assert((engine(1).place - Pga3dPoint(99.55, 0.3, 48)).norm < 1e-9 && engine.forall(_.isCarried))
    assert((car.sources(3).sources.head.place - Pga3dPoint(100.75, 0.05, 51.25)).norm < 1e-9)
  }

  test("walls get more of the tyres where a seat is said to hear less of them, not of the engine, and no more once nobody says so") {
    val car = new CarSources(new SoundWorld)
    car.follow(at(0, 0), isCarried = true, tyreEchoDb = 16)
    assert(car.sources.map(_.sources.map(_.echoDb).distinct) == ArraySeq.fill(3)(ArraySeq(0.0)) ++ ArraySeq.fill(4)(ArraySeq(16.0)))
    car.follow(at(0, 0))
    assert(car.sources.flatMap(_.sources).forall(_.echoDb == 0))
  }

  test("several unlike cars drive at once, each on its bus, and one that is stopped is heard no more") {
    val world = new SoundWorld
    val buses = Seq.tabulate(3)(i => new SoundBus(s"car$i", world.outside))
    val cars = Seq(EngineSound.four, EngineSound.eight, EngineSound.diesel).zipWithIndex.map((sound, i) => new CarSources(world, sound, TyreSound(squealHertz = 800 + 200 * i), seed = i, ofEngine = buses(i), ofTyres = buses(i)))
    val heard = SoundRecording.of(world, frames = 180, dt = 1.0 / 60) { (frame, dt) =>
      for ((car, i) <- cars.zipWithIndex) {
        car.engine.rpm = 1500 + 900 * i
        car.engine.load = 1
        car.engine.throttle = 1
        for (tyre <- car.tyres) tyre.rolling = 15
        car.follow(at(4 * i - 4, 6))
      }
      if (frame == 120) cars.foreach(_.stop())
      world.next(dt, Pga3dMotor.id)
    }
    assert(heard.levelDb(0.5, 1.9) > -40 && heard.levelDb(2.2, 3) == Double.NegativeInfinity)
  }

  test("the exhaust of a car is loud behind it, turns with it, and its sides may be others while it plays") {
    val car = new CarSources(new SoundWorld)
    val exhaust = car.sources.head.sources.find(_.output == EngineVoice.exhaust).get
    val aside = Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(1, 0, 0)).toMotor
    car.follow(aside)
    assert((exhaust.ahead - Pga3dVector(-1, 0, 0)).norm < 1e-9 && exhaust.directivity == Directivity.pipe)
    car.pipe = Directivity.none
    assert(exhaust.directivity.isNone && car.pipe.isNone && car.sources.flatMap(_.sources).count(!_.directivity.isNone) == 0)
  }

  test("the tyres of a car have tones of their own, and keep them as all of them are changed") {
    val car = new CarSources(new SoundWorld)
    def tones: Seq[Double] = car.tyres.map(_.sound.squealHertz)
    val before = tones
    assert(before.distinct.size == 4)
    car.tyre = TyreSound(squealHertz = 650, squealDb = 90)
    assert(tones.zip(before).forall((now, was) => Math.abs(now / was - 0.5) < 1e-9) && car.tyres.forall(_.sound.squealDb == 90) && car.tyre.squealHertz == 650)
  }
}
