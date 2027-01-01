package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.acoustics.Built.*
import me.kright.prostor.model.{Placement, SolidMesh}
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Near walls. Who drives sounds 0.8 m behind their own ears, and walls get it 60 dB louder than they do: so it is the walls that are heard. */
class MirrorSuite extends AnyFunSuite {
  private given Arena = Arena.global()

  private val speed = PhononSimulator.speed
  /** the limiter is so late */
  private val late = 0.003
  private val behind = 0.8
  private val hard = absorbing(0, 0)
  private val fast = 150 / 3.6

  private def solid(material: AcousticMaterial, from: Pga3dPoint, to: Pga3dPoint): AcousticPart = AcousticPart(SolidMesh.box("wall", Pga3dAABB(from, to)), material)

  /** along z on the left side, `metres` away; the ground would be 1.2 m under the ears */
  private def wall(metres: Double, from: Double, to: Double, height: Double = 4, thick: Double = 0.3, material: AcousticMaterial = hard): AcousticPart =
    solid(material, Pga3dPoint(metres, -1.5, from), Pga3dPoint(metres + thick, height - 1.2, to))

  /** pieces of 8 m beginning ahead of the origin, 5 m away, that turn by so many radians from one to the next */
  private def bent(turn: Double): Seq[AcousticPart] = {
    var (x, z) = (5.0, 0.0)
    val pieces = for (i <- 0 until 6) yield {
      val (toX, toZ) = (x + 8 * Math.sin(i * turn), z + 8 * Math.cos(i * turn))
      val corners = ArraySeq(Pga3dPoint(x, -1.5, z), Pga3dPoint(toX, -1.5, toZ), Pga3dPoint(toX, 3, toZ), Pga3dPoint(x, 3, z))
      x = toX
      z = toZ
      AcousticPart(SolidMesh.faces("piece", ArraySeq(corners)), hard)
    }
    pieces :+ wall(5, -200, 0)
  }

  /** @param along  where the ears are along z, by the seconds
   * @param across and along x
   * @param told   each frame */
  private def driven(clip: SoundClip, parts: Seq[AcousticPart], seconds: Double, along: Double => Double = _ => 0, across: Double => Double = _ => 0,
                     told: (AcousticWorld, Double) => Unit = (_, _) => ()): SoundRecording = {
    val sound = new SoundWorld
    sound.fullScaleDb = 130
    Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Speakers)) { acoustics =>
      sound.space = acoustics
      acoustics.add(new AcousticMesh("walls", ArraySeq.from(parts)))
      val source = sound.play(clip, Pga3dPoint(across(0), 0, along(0) - behind), levelDb = 65, isLooped = true)
      source.isCarried = true
      source.echoDb = 60
      SoundRecording.of(sound, (seconds * 60).toInt, 1.0 / 60) { (i, dt) =>
        val t = (i + 1) * dt
        told(acoustics, t)
        source.place = Pga3dPoint(across(t), 0, along(t) - behind)
        sound.next(dt, Pga3dTranslator.addVector(Pga3dVector(across(t), 0, along(t))).toMotor)
      }
    }
  }

  private def image(metres: Double): Double = Math.sqrt(4 * metres * metres + behind * behind)

  /** what stands where the image is, with no wall anywhere */
  private def imageDb(metres: Double): Double = {
    val sound = new SoundWorld
    sound.fullScaleDb = 130
    sound.play(tone(1000), Pga3dPoint(2 * metres, 0, -behind), levelDb = 125, isLooped = true)
    SoundRecording.of(sound, 60, 1.0 / 60)((_, dt) => sound.next(dt, Pga3dTranslator.addVector(Pga3dVector()).toMotor)).levelDb(0.6, 0.9)
  }

  private def steps(heard: SoundRecording, from: Double, to: Double, apart: Double = 0.01): Vector[Double] =
    Iterator.iterate(from)(_ + apart).takeWhile(_ < to - 1e-9).map(t => heard.levelDb(t, t + apart)).toVector

  test("a wall beside one answers as late and as loud as its image, from its side") {
    for (metres <- Seq(0.5, 1.7, 5.0)) {
      val heard = driven(pulse(2000), Seq(wall(metres, -100, 100, height = 50)), seconds = 1)
      val expected = 0.5 + late + (image(metres) - behind) / speed
      val sum = heard.left.zip(heard.right).map((left, right) => left.toDouble * left + right.toDouble * right)
      // without what is heard straight
      val later = ((0.5 + late + 0.0012) * SoundBlock.rate).toInt
      val middle = Iterator.range(later, sum.length).map(i => sum(i) * i).sum / Iterator.range(later, sum.length).map(sum(_)).sum / SoundBlock.rate
      info(f"$metres%.1f m: ${(middle - expected) * 1000}%.2f ms late")
      assert(Math.abs(middle - expected) < 0.0002)

      val steady = driven(tone(1000), Seq(wall(metres, -100, 100, height = 50)), seconds = 1.2)
      info(f"${steady.levelDb(0.8, 1.1)}%.2f dB, ${imageDb(metres)}%.2f of an image")
      assert(Math.abs(steady.levelDb(0.8, 1.1) - imageDb(metres)) < 0.3)
      assert(db(steady.left.map(one => one.toDouble * one).sum / steady.right.map(one => one.toDouble * one).sum) > 6)
    }
  }

  test("in the bass a wall adds and takes what its image says, later by its way less that of the sound itself, for who rides with it too") {
    def heard(isCarried: Boolean, walls: AcousticPart*): SoundRecording = {
      val sound = new SoundWorld
      sound.fullScaleDb = 130
      Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Speakers)) { acoustics =>
        sound.space = acoustics
        if (walls.nonEmpty) acoustics.add(new AcousticMesh("walls", ArraySeq.from(walls)))
        // on the side of the wall, so that both are in one speaker
        val source = sound.play(hiss(1), Pga3dPoint(behind, 0, 0), levelDb = 100, isLooped = true)
        source.isCarried = isCarried
        source.echoDb = 6
        SoundRecording.of(sound, 180, 1.0 / 60)((_, dt) => sound.next(dt, Pga3dTranslator.addVector(Pga3dVector()).toMotor))
      }
    }
    // the hiss begins anew each second, so it is made of whole hertz
    def strengthAt(hertz: Int, heard: SoundRecording): Double = {
      val turns = Iterator.range(SoundBlock.rate, 2 * SoundBlock.rate).map(i => (sample = heard.left(i), turn = 2 * Math.PI * hertz * i / SoundBlock.rate)).toSeq
      Math.hypot(turns.map(it => it.sample * Math.cos(it.turn)).sum, turns.map(it => it.sample * Math.sin(it.turn)).sum)
    }
    val metres = 2.0
    val image = 2 * metres - behind
    for (isCarried <- Seq(true, false)) {
      val (walled, open) = (heard(isCarried, wall(metres, -30, 30)), heard(isCarried))
      val found = for (hertz <- Seq(20, 30, 40, 50, 60, 75, 90, 105, 130, 150, 200)) yield {
        val strength = SoundLevel.gain(6) * behind / image
        val late = 2 * Math.PI * hertz * (image - behind) / PhononSimulator.speed
        (hertz = hertz, db = 20 * Math.log10(strengthAt(hertz, walled) / strengthAt(hertz, open)), byHand = 20 * Math.log10(Math.hypot(1 + strength * Math.cos(late), strength * Math.sin(late))))
      }
      info(found.map(it => f"${it.hertz} Hz ${it.db}%.1f, by hand ${it.byHand}%.1f").mkString("; "))
      assert(found.forall(it => Math.abs(it.db - it.byHand) < 0.1) && found.map(_.db).min < -3 && found.map(_.db).max > 2)
    }
  }

  test("who draws away from a wall hears neither a step nor it twice where the image becomes an echo") {
    def metres(t: Double) = 1 + 39 * Math.max(0.0, t - 0.5) / 6
    for (material <- Seq(hard, absorbing(0.3, 0.3))) {
      val heard = driven(hiss(6.5), Seq(wall(0, -400, 400, height = 100, material = material)), seconds = 6.5, across = t => -metres(t))
      val off = for (i <- 0 until 28) yield heard.levelDb(0.7 + i * 0.2, 0.9 + i * 0.2) + 20 * Math.log10(image(metres(0.8 + i * 0.2)))
      info(off.map(one => f"$one%.1f").mkString(" "))
      // the air takes what is high, evenly
      assert(off.zip(off.tail).forall((one, next) => Math.abs(next - one) < 1) && off.head - off.last < 4.5)
    }
  }

  test("driving onto a wall raises a tone as Doppler says, and along it leaves it alone") {
    for (kmh <- Seq(60.0, 108.0, 150.0)) {
      val v = kmh / 3.6
      val onto = driven(tone(1000), Seq(solid(hard, Pga3dPoint(-100, -10, 0), Pga3dPoint(100, 50, 1))), seconds = 1.1, along = t => -3 - v * 1.2 + v * t)
      val along = driven(tone(1000), Seq(wall(5, -100, 200, height = 100)), seconds = 1.5, along = v * _)
      assert(Math.abs(onto.toneAt(0.95) - 1000 * (speed + v) / (speed - v)) < 1, kmh)
      assert(Math.abs(along.toneAt(1) - 1000) < 0.05 && roughness(along.left, 1000, from = 0.5) < 1.05, kmh)
    }
  }

  test("posts ten metres apart are told apart at 150 km/h, each like the others") {
    val posts = for (i <- 0 until 25) yield wall(4, i * 10.0, i * 10.0 + 0.3, height = 1.5, thick = 0.2)
    val levels = steps(driven(hiss(5), posts, seconds = 5, along = fast * _), from = 0.6, to = 5)
    val peaks = levels.indices.drop(3).dropRight(3).filter(i => levels(i) == levels.slice(i - 3, i + 4).max && levels(i) > levels.max - 8)
    val apart = peaks.zip(peaks.tail).map((one, next) => (next - one) * 0.01)
    info(f"${peaks.size} posts, ${apart.min}%.2f to ${apart.max}%.2f s apart, ${peaks.map(levels(_)).min}%.1f to ${peaks.map(levels(_)).max}%.1f dB, between them ${levels.sorted.apply(levels.size / 2)}%.1f")
    assert(peaks.size == 18 && apart.forall(one => Math.abs(one - 10 / fast) < 0.021))
    assert(peaks.map(levels(_)).max - peaks.map(levels(_)).min < 3 && levels.sorted.apply(levels.size / 2) < peaks.map(levels(_)).min - 20)
  }

  test("an end, a gap, a bend and a step of a wall come and go softly, and a wall that bends is one") {
    def past(clip: SoundClip, parts: Seq[AcousticPart]) = driven(clip, parts, seconds = 1.5, along = t => fast * (t - 1))
    val places = Seq(
      "an end" -> Seq(wall(5, -200, 0)), "a gap" -> Seq(wall(5, -200, -2.5), wall(5, 2.5, 200)), "a step" -> Seq(wall(5, -200, 0), wall(5.5, 0, 200)),
      "a gap, and a house behind" -> Seq(wall(5, -200, -2.5), wall(5, 2.5, 200), wall(9, -200, 200)), "it bends away" -> bent(0.07), "it bends in" -> bent(-0.07))
    val levels = places.map { (name, parts) =>
      val rough = roughness(past(tone(1000), parts).left, 1000, from = 0.6)
      val heard = steps(past(hiss(2), parts), from = 0.6, to = 1.5)
      info(f"$name: a tone bends by $rough%.2f; ${heard.min}%.1f to ${heard.max}%.1f dB")
      assert(rough < 1.3, name)
      name -> heard
    }.toMap
    val end = levels("an end")
    val whole = end.take(20).sum / 20
    // the sound of the end is 30 ms on its way
    val fall = end.indices.filter(i => end(i) < whole - 1 && end(i) > whole - 20)
    assert(fall.size >= 2 && fall.size <= 5 && Math.abs(fall.head * 0.01 + 0.6 - 1.0 - (image(5) / speed - 0.02)) < 0.03)
    assert(levels("a gap").min < whole - 25 && Math.abs(levels("a gap").last - whole) < 1)
    // that is 5 dB farther away, and is there where the near one is not
    assert(Math.abs(levels("a gap, and a house behind").slice(39, 46).max - (whole + 20 * Math.log10(image(5) / image(9)))) < 1.5)
    for (name <- Seq("a step", "it bends away", "it bends in")) assert(levels(name).min > whole - 6 && levels(name).max < whole + 3, name)
  }

  test("a thin wall is one mirror, and what stands behind another wall is none") {
    def loud(parts: AcousticPart*) = driven(hiss(), parts, seconds = 1.3).levelDb(0.7, 1.2)
    val one = loud(wall(4, -100, 100, thick = 1))
    for (thick <- Seq(0.05, 0.1, 0.2)) assert(Math.abs(loud(wall(4, -100, 100, thick = thick)) - one) < 0.3, thick)
    assert(Math.abs(loud(wall(4, -100, 100), wall(6, -100, 100)) - one) < 0.3)
    val (fence, both) = (loud(wall(3, -100, 100, thick = 0.02, material = AcousticMaterial.fence)), loud(wall(3, -100, 100, thick = 0.02, material = AcousticMaterial.fence), wall(5, -100, 100)))
    val far = loud(wall(5, -100, 100))
    info(f"a wall $one%.1f dB; a fence $fence%.1f, with a wall 2 m behind it $both%.1f, that alone $far%.1f")
    assert(fence < one - 5 && both > far - 4 && both < far + 1)
  }

  test("a wall that throws back what sounds behind it in a garage is not heard outside of that") {
    def loud(hasMirrors: Boolean, isOpen: Boolean) = recorded(frames = 80) { (sound, acoustics) =>
      acoustics.hasMirrors = hasMirrors
      val sides = Seq(solid(hard, Pga3dPoint(8, -1.5, -5), Pga3dPoint(8.3, 3, 5)), solid(hard, Pga3dPoint(3, -1.5, -5), Pga3dPoint(8, 3, -4.7)), solid(hard, Pga3dPoint(3, -1.5, 4.7), Pga3dPoint(8, 3, 5)),
        solid(hard, Pga3dPoint(3, 3, -5), Pga3dPoint(8, 3.3, 5)))
      acoustics.add(new AcousticMesh("garage", ArraySeq.from(if (isOpen) sides else sides :+ solid(hard, Pga3dPoint(3, -1.5, -5), Pga3dPoint(3.3, 3, 5)))))
      sound.play(hiss(), Pga3dPoint(5, 0, 0), levelDb = 100, isLooped = true)
      nothing
    }.levelDb(0.8, 1.3)
    val (open, closed, without) = (loud(hasMirrors = true, isOpen = true), loud(hasMirrors = true, isOpen = false), loud(hasMirrors = false, isOpen = false))
    info(f"open $open%.1f dB, closed $closed%.1f, closed without mirrors $without%.1f")
    // some of it comes through the wall, as of what is heard straight
    assert(closed < open - 10 && closed < without + 1.5)
  }

  test("a car that passes who stands before a wall is heard from it too, and bends its tone as it goes") {
    val v = 30.0
    def heard(clip: SoundClip) = recorded(frames = 180) { (sound, acoustics) =>
      acoustics.add(box("wall", hard, Pga3dPoint(-300, -1.5, 9), Pga3dPoint(300, 30, 10)))
      val car = sound.play(clip, Pga3dPoint(-1.5 * v, -1, 5), levelDb = 100, isLooped = true)
      frame => car.place = Pga3dPoint(((frame + 1) / 60.0 - 1.5) * v, -1, 5)
    }
    val rough = roughness(heard(tone(500)).left, 500, from = 0.5)
    info(f"$rough%.2f of the tone")
    assert(rough < 2)
  }

  test("mirrors are taken away and given back in the middle of a tone, and without them a wall beside one is silent") {
    val heard = driven(tone(1000), Seq(wall(1.5, -100, 100)), seconds = 2, told = (acoustics, t) => acoustics.hasMirrors = t < 0.8 || t > 1.4)
    assert(heard.levelDb(1, 1.3) < heard.levelDb(0.5, 0.7) - 30 && Math.abs(heard.levelDb(1.7, 1.9) - heard.levelDb(0.5, 0.7)) < 0.1)
    assert(roughness(heard.left, 1000, from = 0.4) < 1.1)
  }

  test("the index of upright walls finds what is there, each triangle once, large ones too") {
    val random = new java.util.Random(1)
    def number(most: Double) = (random.nextDouble() * 2 - 1) * most
    val parts = for (i <- 0 until 400) yield {
      val (x, z, size) = (number(200), number(200), if (i % 100 == 0) 2000.0 else 12.0)
      val turn = Placement.at(x, 0, z, yaw = number(3), pitch = number(1))
      AcousticPart(SolidMesh.faces("piece", ArraySeq(ArraySeq(Pga3dPoint(0, 0, 0), Pga3dPoint(size, 0, 0), Pga3dPoint(size, 4, 0), Pga3dPoint(0, 4, 0)))), hard, turn)
    }
    val walls = new UprightWalls(new AcousticMesh("pieces", ArraySeq.from(parts)), Placement.at(7, 1, -9, yaw = 0.4))
    assert(walls.size > 300 && walls.size < 800)
    for (_ <- 0 until 50) {
      val (x, z, reach) = (number(200), number(200), 10 + number(9))
      var found = Vector.empty[Int]
      walls.around(x, z, reach)(found :+= _)
      assert(found.distinct == found)
      def isWithin(at: Int) = {
        val (xs, zs) = (Seq(0, 3, 6).map(k => walls.numbers(at + k)), Seq(2, 5, 8).map(k => walls.numbers(at + k)))
        xs.min < x + reach && xs.max > x - reach && zs.min < z + reach && zs.max > z - reach
      }
      assert((0 until walls.size).map(_ * WallTriangle.size).filter(isWithin).toSet.subsetOf(found.toSet))
    }
  }
}
