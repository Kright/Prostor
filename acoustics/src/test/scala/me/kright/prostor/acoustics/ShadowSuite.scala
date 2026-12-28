package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.acoustics.Built.*
import me.kright.prostor.model.SolidMesh
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.{roughness, tone}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class ShadowSuite extends AnyFunSuite {
  private val behindWall = Pga3dPoint(0, 0, 10)
  private val carBox = Pga3dAABB(Pga3dPoint(-1, -1, -2), Pga3dPoint(1, 0.5, 2))

  /** in the open, so that no echo adds to what comes through: it throws nothing back */
  private def wall(like: AcousticMaterial): AcousticMesh =
    box("wall", like.copy(absorption = AcousticBands(1, 1, 1)), Pga3dPoint(-30, -30, 5), Pga3dPoint(30, 30, 5.2))

  private def moved(x: Double, y: Double, z: Double) = Pga3dTranslator.addVector(Pga3dVector(x, y, z)).toMotor

  /** how many decibels less than with nothing there */
  private def loss(hertz: Double)(build: (SoundWorld, AcousticWorld) => Unit): Double = {
    def level(isBuilt: Boolean) = recorded() { (sound, acoustics) =>
      if (isBuilt) build(sound, acoustics)
      sound.play(tone(hertz), behindWall, levelDb = 90, isLooped = true)
      nothing
    }.levelDb(0.3, 0.9)
    level(false) - level(true)
  }

  test("a wall takes in each band what its material says, and never more than 15, 21 and 24 dB") {
    for ((name, material, expected) <- Seq(("foliage", AcousticMaterial.foliage, Seq(1.9, 3.1, 8.0)), ("fence", AcousticMaterial.fence, Seq(0.4, 0.4, 0.4)), ("concrete", AcousticMaterial.concrete, Seq(15.0, 21.0, 24.0)))) {
      val taken = for ((hertz, least) <- Seq(100.0, 2500.0, 16000.0).zip(expected)) yield {
        // a thick one is met twice, and is the root of both
        val lost = loss(hertz)((_, acoustics) => acoustics.add(wall(material)))
        assert(Math.abs(lost - least) < 1.7, s"$name at $hertz Hz")
        lost
      }
      info(s"$name: " + taken.map(lost => f"$lost%.1f dB").mkString(", "))
    }
  }

  test("a box that stands between takes what its material says, and none if it stands aside or is closed") {
    def lost(x: Double, isClosed: Boolean = false) = loss(2500) { (_, acoustics) =>
      val lorry = acoustics.addMoving(Pga3dAABB(Pga3dPoint(-6, -2, -1), Pga3dPoint(6, 2, 1)), AcousticMaterial.foliage, "a lorry")
      lorry.move(moved(x, 0, 5))
      if (isClosed) lorry.close()
    }
    val (between, aside, closed) = (lost(0), lost(20), lost(0, isClosed = true))
    info(f"between $between%.2f dB, aside $aside%.2f, closed $closed%.2f")
    assert(Math.abs(between - 3.1) < 1 && Math.abs(aside) < 1e-6 && Math.abs(closed) < 1e-6)
  }

  test("a car that goes behind a house and out again is shadowed and heard again without a click") {
    val hertz = 300.0
    var passing = Vector.empty[Double]
    val heard = recorded(frames = 240) { (sound, acoustics) =>
      acoustics.add(box("house", absorbing(1, 0), Pga3dPoint(-4, -5, 5), Pga3dPoint(4, 5, 9)))
      val car = sound.play(tone(hertz), Pga3dPoint(-20, 0, 15), levelDb = 90, isLooped = true)
      frame => {
        car.place = Pga3dPoint(-20 + frame / 6.0, 0, 15)
        passing :+= car.passing
        if (frame == 120) assert(sound.explain(car).contains("behind `house`"), sound.explain(car))
        if (frame == 10 || frame == 239) assert(!sound.explain(car).contains("behind"), sound.explain(car))
      }
    }
    val worst = Math.max(roughness(heard.left, hertz, from = 0.1), roughness(heard.right, hertz, from = 0.1))
    info(f"$worst%.2f of the tone; least power ${db(passing.min)}%.1f dB")
    assert(worst < 2.5)
    assert(passing(10) == 1 && passing.last == 1 && Math.abs(db(passing(120)) + 21) < 0.5)
  }

  test("what drives by a corner passes into the shadow as softly as a thing of 4 m, however small its radius") {
    var passing = Vector.empty[Double]
    recorded(frames = 180) { (sound, acoustics) =>
      acoustics.add(box("house", absorbing(1, 0), Pga3dPoint(-40, -5, 14), Pga3dPoint(0, 5, 15)))
      val car = sound.play(tone(300), Pga3dPoint(20, 0, 30), levelDb = 90, isLooped = true)
      frame => {
        car.place = Pga3dPoint(15 - frame / 6.0, 0, 30)
        passing :+= car.passing
      }
    }
    val seconds = passing.count(power => db(power) < -2 && db(power) > -18) / 60.0
    info(f"$seconds%.2f s from -2 dB to -18 at 10 m/s")
    assert(passing.head == 1 && db(passing.last) < -20 && seconds > 0.25 && seconds < 0.6)
  }

  test("a source that stands close before a box is heard whole from its side, and not at all through the box") {
    def lost(listener: Double) = {
      var passing = 0.0
      recorded(head = moved(0, 0, listener)) { (sound, acoustics) =>
        acoustics.addMoving(Pga3dAABB(Pga3dPoint(-6, -2, -0.1), Pga3dPoint(6, 2, 0.1)), AcousticMaterial.concrete, "a fence").move(moved(0, 0, 10.5))
        val source = sound.play(tone(300), Pga3dPoint(0, 0, 10), levelDb = 90, isLooped = true)
        _ => passing = source.passing
      }
      db(passing)
    }
    assert(lost(listener = 0) == 0 && lost(listener = 20) < -20)
  }

  test("a wall of a single sheet hides from both its sides") {
    for (corners <- Seq(Seq((-30, -30), (30, -30), (30, 30), (-30, 30)), Seq((-30, 30), (30, 30), (30, -30), (-30, -30)))) {
      given Arena = Arena.global()
      val sheet = SolidMesh.faces("sheet", ArraySeq(ArraySeq.from(corners.map((x, y) => Pga3dPoint(x, y, 5)))))
      val lost = loss(2500)((_, acoustics) => acoustics.add(new AcousticMesh("sheet", ArraySeq(AcousticPart(sheet, absorbing(1, 0))))))
      assert(Math.abs(lost - 21) < 1.7)
    }
  }

  test("a ball that is half hidden is heard by half") {
    val half = loss(2500)((_, acoustics) => acoustics.add(box("wall", absorbing(1, 0), Pga3dPoint(-30, -30, 5), Pga3dPoint(0, 30, 5.1))))
    info(f"$half%.1f dB")
    assert(half > 3 && half < 9)
  }

  test("the first blow of a sound behind a wall does not come through it") {
    val heard = recorded(frames = 30) { (sound, acoustics) =>
      acoustics.add(wall(AcousticMaterial.concrete))
      sound.play(tone(2500), behindWall, levelDb = 90, isLooped = true)
      nothing
    }
    // 10 m are 29 ms, and the limiter is 3 ms late
    val (first, later) = (heard.levelDb(0.036, 0.05), heard.levelDb(0.3, 0.4))
    info(f"$first%.1f dB at first, $later%.1f later")
    assert(first < later + 1)
  }

  private def hum(sound: SoundWorld, place: Pga3dPoint): SoundSource = sound.play(hiss(), place, levelDb = 90, isLooped = true)

  private def assertSame(one: SoundRecording, other: SoundRecording): Unit =
    assert(one.left.sameElements(other.left) && one.right.sameElements(other.right) && one.levelDb() > -90)

  for (ears <- Ears.values) test(s"$ears: where nothing stands between, and over flat ground too, all is to the bit as without walls") {
    val places = Seq(Pga3dPoint(3, 0, 4), Pga3dPoint(-20, 5, 2), Pga3dPoint(60, 0, -3))
    def heard(isBuilt: Boolean) = recorded(ears = ears) { (sound, acoustics) =>
      if (isBuilt) {
        acoustics.add(ground(AcousticMaterial.asphalt, y = -1.7))
        acoustics.addMoving(carBox, AcousticMaterial.steel).move(moved(0, 0, 40))
      }
      val sources = places.map(hum(sound, _))
      frame => sources(0).place = Pga3dPoint(3, 0, 4 + frame * 0.1)
    }
    assertSame(heard(isBuilt = true), heard(isBuilt = false))
  }

  test("who sits in a car is not shut out by it, nor is its engine for who stands outside") {
    val placeOutside = Pga3dPoint(8, 0, 0)
    def heard(isBuilt: Boolean) = recorded() { (sound, acoustics) =>
      if (isBuilt) {
        acoustics.addMoving(carBox, AcousticMaterial.steel)
        acoustics.addMoving(carBox, AcousticMaterial.steel).move(moved(-8, 0, 0))
      }
      hum(sound, placeOutside)
      hum(sound, Pga3dPoint(-8, 0, 1))
      nothing
    }
    assertSame(heard(isBuilt = true), heard(isBuilt = false))
  }

  test("what rides with the listener has no shadow") {
    def heard(isBuilt: Boolean) = recorded() { (sound, acoustics) =>
      if (isBuilt) acoustics.add(wall(AcousticMaterial.concrete))
      hum(sound, behindWall).isCarried = true
      nothing
    }
    assertSame(heard(isBuilt = true), heard(isBuilt = false))
  }

  test("a ground that is coarser than what stands on it, and lies a little above it, hides nothing") {
    def heard(isBuilt: Boolean) = recorded() { (sound, acoustics) =>
      if (isBuilt) acoustics.add(ground(absorbing(1, 0), y = 0.3))
      hum(sound, Pga3dPoint(5, 0.1, 20))
      nothing
    }
    assertSame(heard(isBuilt = true), heard(isBuilt = false))
  }

  test("walls that come and go while it sounds are heard, and do not click") {
    val hertz = 300.0
    val heard = recorded(frames = 180) { (sound, acoustics) =>
      sound.play(tone(hertz), behindWall, levelDb = 90, isLooped = true)
      var standing: StandingMesh | Null = null
      frame => {
        if (frame == 60) standing = acoustics.add(wall(AcousticMaterial.concrete))
        if (frame == 120) standing.nn.close()
      }
    }
    val levels = Seq(0.8, 1.8, 2.8).map(from => heard.levelDb(from, from + 0.1))
    info(levels.map(level => f"$level%.1f dB").mkString(", "))
    assert(levels(0) - levels(1) > 13 && Math.abs(levels(0) - levels(2)) < 0.1)
    assert(roughness(heard.left, hertz, from = 0.1) < 2.5)
  }

  test("the choice of who is heard counts the walls: a near sound behind one gives way to farther ones that are free") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    Using.resource(new AcousticWorld(AcousticQuality.Light, Ears.Speakers)) { acoustics =>
      sound.space = acoustics
      acoustics.add(wall(AcousticMaterial.concrete))
      val hidden = hum(sound, behindWall)
      val free = Seq.tabulate(16)(i => hum(sound, Pga3dPoint(i - 8, 0, -20)))
      SoundRecording.of(sound, 40, 1.0 / 60) { (frame, dt) =>
        sound.next(dt, Tones.still)
        if (frame == 2) assert(sound.explain(hidden).startsWith("heard"), sound.report)
        if (frame == 39) assert(free.forall(sound.explain(_).startsWith("heard")) && sound.explain(hidden).startsWith("not heard"), sound.report)
      }
    }
  }
}
