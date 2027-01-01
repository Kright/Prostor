package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class EchoBusSuite extends AnyFunSuite {
  private val dt = 1.0 / 60

  /** a tone from the left on the bus `cars`, far from the limiter
   *
   * @param prepare is given the world and `cars` */
  private def recorded(space: SoundSpace = new WallSpace)(prepare: (SoundWorld, SoundBus) => Int => Unit): SoundRecording = {
    val sound = new SoundWorld
    sound.fullScaleDb = 110
    sound.space = space
    val cars = new SoundBus("cars", sound.outside)
    sound.play(tone(500), Pga3dPoint(3, 0, 4), levelDb = 100, isLooped = true, bus = cars)
    val frame = prepare(sound, cars)
    SoundRecording.of(sound, 60, dt) { (i, _) =>
      frame(i)
      sound.next(dt, still)
    }
  }

  private def walls(sound: SoundWorld): SoundBus = {
    val bus = new SoundBus("walls", sound.outside)
    sound.echoBus = bus
    bus
  }

  private val silence: SoundEffect = (left, right) => for (ear <- Seq(left, right)) java.util.Arrays.fill(ear, 0f)
  private val nothing: Int => Unit = _ => ()
  private val all = recorded()((_, _) => nothing)
  private val direct = recorded(TwoSpeakers)((_, _) => nothing)

  private def assertAlike(one: SoundRecording, other: SoundRecording): Unit =
    assert(one.left.zip(other.left).forall((a, b) => Math.abs(a - b) < 1e-6) && one.right.zip(other.right).forall((a, b) => Math.abs(a - b) < 1e-6))

  test("what a space answers is on `outside`, and on a bus of its own the sum is the same") {
    assert((new SoundWorld).echoBus.name == "outside" && all.levelDb(0.5) > direct.levelDb(0.5) + 3)
    assertAlike(recorded()((sound, _) => { walls(sound); nothing }), all)
  }

  test("that bus muted, by its gain, by the player or by an effect, only the sound itself is left") {
    assertAlike(recorded()((sound, _) => { walls(sound).gain = 0; nothing }), direct)
    assertAlike(recorded()((sound, _) => { walls(sound); sound.settings = sound.settings.withVolume("walls", 0); nothing }), direct)
    val byEffect = recorded()((sound, _) => { walls(sound).effects = ArraySeq(silence); nothing })
    assert(byEffect.left.sameElements(direct.left) && Math.abs(byEffect.levelDb(0.2) - direct.levelDb(0.2)) < 1e-3)
  }

  test("beside `outside`, which is muted, the walls are heard alone, and the meter of their bus shows them alone while all is heard") {
    var words = ""
    def shown(parentOf: SoundWorld => SoundBus, outsideGain: Double): (heard: SoundRecording, power: Double) = {
      var power = 0.0
      val heard = recorded() { (sound, _) =>
        val bus = new SoundBus("walls", parentOf(sound))
        sound.echoBus = bus
        sound.outside.gain = outsideGain
        i => if (i == 59) {
          power = sound.mixer.nn.buses(bus.index).power
          words = sound.report
        }
      }
      (heard = heard, power = power)
    }
    val (alone, among) = (shown(_.master, outsideGain = 0), shown(_.outside, outsideGain = 1))
    assert(alone.heard.left.forall(_ == 0) && words.contains("bus walls: peak"), words)
    assert(alone.power == among.power && Math.abs(10 * Math.log10(alone.power) - alone.heard.levelDb(0.5)) < 1)
    val sum = new SoundRecording(alone.heard.left.zip(direct.left).map(_ + _), alone.heard.right.zip(direct.right).map(_ + _))
    assertAlike(sum, all)
    def fadedIn(heard: SoundRecording): SoundRecording = new SoundRecording(heard.left.drop(4800), heard.right.drop(4800))
    assertAlike(fadedIn(recorded()((_, cars) => { cars.effects = ArraySeq(silence); nothing })), fadedIn(alone.heard))
  }

  test("a gain of the bus of a source turns its echoes down once, wherever theirs is, and that bus muted they are gone") {
    def told(prepare: (SoundWorld, SoundBus) => Unit): Double = {
      val space = new WallSpace
      recorded(space) { (sound, cars) =>
        cars.gain = 0.5
        prepare(sound, cars)
        nothing
      }
      space.busGain
    }
    assert(Math.abs(told((_, _) => ()) - 0.5) < 1e-6 && Math.abs(told((sound, _) => walls(sound)) - 0.5) < 1e-6)
    assert(Math.abs(told((sound, _) => sound.echoBus = new SoundBus("walls", sound.master)) - 0.5) < 1e-6)
    assert(told((sound, cars) => sound.echoBus = new SoundBus("walls", cars)) == 1 && told((sound, cars) => sound.echoBus = cars) == 1)
    assert(told((_, cars) => cars.gain = 0) == 0)
  }

  test("another bus while it plays, one that is new too, is crossfaded without a step, and a space that is replaced answers there too") {
    val sound = new SoundWorld
    sound.space = new HummingSpace
    // far from the limiter
    sound.master.gain = 0.5
    val loud = new SoundBus("loud", sound.outside)
    val heard = SoundRecording.of(sound, 90, dt) { (i, _) =>
      if (i == 30) sound.echoBus = loud
      if (i == 45) {
        val soft = new SoundBus("soft", sound.outside)
        soft.gain = 0.5
        sound.echoBus = soft
      }
      if (i == 75) sound.space = new HummingSpace
      sound.next(dt, still)
    }
    val steady = heard.left.slice((0.4 * SoundBlock.rate).toInt, (0.7 * SoundBlock.rate).toInt)
    assert(steady.forall(it => Math.abs(it - steady.head) < 1e-6))
    val after = heard.left.drop((0.4 * SoundBlock.rate).toInt)
    assert(after.sliding(2).forall(it => Math.abs(it(1) - it(0)) < 1e-3) && Math.abs(after.last - steady.head / 2) < 1e-6)
  }

  test("a space that answers with what is no number spoils no other bus, and a bus of another world is refused") {
    val spoiled = recorded(new WallSpace(isNumber = false))((sound, _) => { walls(sound); nothing })
    assertAlike(spoiled, direct)
    assert(intercept[IllegalArgumentException]((new SoundWorld).echoBus = (new SoundWorld).outside).getMessage.contains("of this world"))
  }
}
