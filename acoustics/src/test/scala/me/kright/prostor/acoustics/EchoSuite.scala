package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.acoustics.Built.*
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.*
import org.scalatest.funsuite.AnyFunSuite

class EchoSuite extends AnyFunSuite {
  private val speed = SoundAir().speed
  /** the limiter is so late */
  private val late = 0.003
  /** of what comes within it an ear makes one sound with the first */
  private val early = 0.01
  private val hertz = 2000.0

  /** what comes after the sound itself over that, and when, on the mean, after it */
  private def echo(heard: SoundRecording, metres: Double, until: Double = 1.4): (loud: Double, seconds: Double) = {
    val direct = 0.5 + late + metres / speed
    val steps = Iterator.iterate(direct + early)(_ + 0.001).takeWhile(_ < until).map(from => (from + 0.0005 - direct, energy(heard, from, from + 0.001))).toVector
    val sum = steps.map(_._2).sum
    (loud = sum / energy(heard, direct - 0.004, direct + 0.004), seconds = steps.map(_ * _).sum / sum)
  }

  /** as [[Built.pulse]], but once */
  private val onePulse = SoundClip.of(4)(t => Math.exp(-Math.pow((t - 0.5) / 0.00025, 2)) * Math.sin(2 * Math.PI * hertz * t))

  for (quality <- AcousticQuality.values) test(s"$quality: a single wall answers when and as loud as a mirror image behind it would") {
    for (metres <- Seq(8.0, 20.0, 40.0)) {
      val found = for (k <- 0 until 8) yield {
        val turn = Placement.at(0, 0, 0, yaw = 0.1 + k * Math.PI / 4, pitch = 0.3 * (k % 3))
        echo(recorded(quality, frames = 90) { (sound, acoustics) =>
          acoustics.add(box("wall", absorbing(0.03, 0.05), Pga3dPoint(-300, -300, metres), Pga3dPoint(300, 300, metres + 1)), turn)
          sound.play(pulse(hertz), turn(Pga3dPoint(0, 0, -3)), levelDb = 90)
          nothing
        }, metres = 3)
      }
      val image = 2 * metres + 3
      val loud = found.map(one => db(one.loud / (0.97 * 9 / (image * image))))
      val seconds = found.map(_.seconds).sum / found.size
      info(f"$metres%.0f m: ${loud.sum / loud.size}%.1f dB louder than the image, ${loud.min}%.1f to ${loud.max}%.1f; after ${seconds * 1000}%.1f ms, the image after ${2 * metres / speed * 1000}%.1f")
      assert(Math.abs(loud.sum / loud.size) < 2.2 && loud.forall(Math.abs(_) < 3.5))
      // what the wall scatters comes later than its mirror
      val lag = seconds - 2 * metres / speed
      assert(lag > -0.002 && lag < 0.003 + 0.1 * metres / speed)
    }
  }

  test("a wall answers a thing that is loud on one side alike, however it stands, and with the mean of all its sides") {
    def loud(directivity: Directivity, ahead: Pga3dVector) = {
      val heard = recorded(frames = 90) { (sound, acoustics) =>
        acoustics.add(box("wall", absorbing(0.03, 0.05), Pga3dPoint(-300, -300, 20), Pga3dPoint(300, 300, 21)))
        val source = sound.play(pulse(hertz), Pga3dPoint(0, 0, -3), levelDb = 90)
        source.directivity = directivity
        source.ahead = ahead
        nothing
      }
      (direct = energy(heard, 0.5, 0.52), wall = energy(heard, 0.6, 1.4))
    }
    val sides = Directivity(-12, -12)
    val plain = loud(Directivity.none, Pga3dVector(0, 0, 1))
    val (towards, away) = (loud(sides, Pga3dVector(0, 0, 1)), loud(sides, Pga3dVector(0, 0, -1)))
    assert(Math.abs(db(away.direct / towards.direct) + 12) < 0.3 && Math.abs(db(towards.direct / plain.direct)) < 0.1)
    assert(Math.abs(db(away.wall / towards.wall)) < 0.1 && Math.abs(db(away.wall / plain.wall) + 4.7) < 0.2)
  }

  test("walls get as much more of a thing as `echoDb` says, and who listens to it the same; what is no number they do not get") {
    def loud(echoDb: Double) = {
      val heard = recorded(frames = 90) { (sound, acoustics) =>
        acoustics.add(box("wall", absorbing(0.03, 0.05), Pga3dPoint(-300, -300, 20), Pga3dPoint(300, 300, 21)))
        val source = sound.play(pulse(hertz), Pga3dPoint(0, 0, -3), levelDb = 90)
        source.isCarried = true
        source.echoDb = echoDb
        nothing
      }
      (direct = energy(heard, 0.49, 0.52), wall = energy(heard, 0.6, 1.4))
    }
    val plain = loud(0)
    for (more <- Seq(6.0, -10.0)) {
      val other = loud(more)
      assert(other.direct == plain.direct && Math.abs(db(other.wall / plain.wall) - more) < 0.1)
    }
    assert(loud(Double.NaN).wall < 1e-6 * plain.wall)
  }

  test("a hedge and a fence throw back little of what a house does") {
    def loud(material: AcousticMaterial) = db(echo(recorded(frames = 90) { (sound, acoustics) =>
      acoustics.add(box("wall", material, Pga3dPoint(-300, -300, 20), Pga3dPoint(300, 300, 21)))
      sound.play(pulse(hertz), Pga3dPoint(0, 0, -3), levelDb = 90)
      nothing
    }, metres = 3).loud)
    val (house, hedge, fence) = (loud(AcousticMaterial.brick), loud(AcousticMaterial.foliage), loud(AcousticMaterial.fence))
    info(f"a house $house%.1f dB of the sound itself, a hedge $hedge%.1f, a fence $fence%.1f")
    assert(hedge < house - 4 && fence < house - 9)
  }

  test("a source without an echo sounds in a street as on a field, to the bit") {
    def heard(isBuilt: Boolean) = recorded() { (sound, acoustics) =>
      if (isBuilt) acoustics.add(box("street", absorbing(0.03, 0.1), Pga3dPoint(-8, -5, -100), Pga3dPoint(-7, 20, 100)))
      sound.add(new SoundSource(new SteadyHiss, Pga3dPoint(0.4, 0, 0), levelDb = 90, hasEcho = false))
      nothing
    }
    val (street, field) = (heard(isBuilt = true), heard(isBuilt = false))
    assert(street.left.sameElements(field.left) && street.right.sameElements(field.right) && field.levelDb() > -90)
  }

  test("an echo comes from where the wall is") {
    for ((name, side) <- Seq("left" -> 1, "right" -> -1)) {
      val heard = recorded(frames = 90) { (sound, acoustics) =>
        acoustics.add(box("wall", absorbing(0.03, 0.05), Pga3dPoint(20, -300, -300), Pga3dPoint(21, 300, 300)), Placement.at(0, 0, 0, yaw = if (side > 0) 0 else Math.PI))
        sound.play(pulse(hertz), Pga3dPoint(0, 0, 3), levelDb = 90)
        nothing
      }
      val from = ((0.5 + 0.05) * SoundBlock.rate).toInt
      def loud(ear: Array[Float]) = ear.drop(from).map(sample => sample.toDouble * sample).sum
      val difference = db(loud(heard.left) / loud(heard.right))
      info(f"a wall to the $name: the left ear is louder by $difference%.1f dB")
      assert(difference * side > 2)
    }
  }

  for (share <- Seq(0.1, 0.25); quality <- AcousticQuality.values)
    test(s"$quality: a closed room that takes $share of all that meets a wall rings as long and as loud as the formulas say") {
      val (x, y, z) = (12.0, 5.0, 10.0)
      val source = Pga3dPoint(3, 0, 1)
      val heard = recorded(quality, frames = 210) { (sound, acoustics) =>
        acoustics.add(box("room", absorbing(share, 0.3), Pga3dPoint(-5, -2, -4), Pga3dPoint(x - 5, y - 2, z - 4)))
        sound.play(onePulse, source, levelDb = 90)
        nothing
      }
      val metres = (source - Pga3dPoint(0, 0, 0)).norm
      val (volume, walls) = (x * y * z, 2 * (x * y + x * z + y * z))
      val sabine = 0.161 * volume / (walls * share)
      val eyring = 0.161 * volume / (-walls * Math.log(1 - share))
      // dB for each twentieth of a second, over the response's end and on, to a millionth: a line
      val air = 0.0017 * speed * 20 / Math.log(10)
      val times = Iterator.iterate(0.575)(_ + 0.05).takeWhile(_ < 0.5 + 60 / (60 / eyring + air)).toVector
      val levels = times.map(time => db(energy(heard, time - 0.025, time + 0.025)))
      val (middle, level) = (times.sum / times.size, levels.sum / levels.size)
      val slope = times.zip(levels).map((time, one) => (time - middle) * (one - level)).sum / times.map(time => Math.pow(time - middle, 2)).sum
      val off = times.zip(levels).map((time, one) => Math.abs(one - level - slope * (time - middle))).max
      val found = 60 / (-slope - air)
      val direct = 0.5 + late + metres / speed
      val loud = db(energy(heard, direct + early, 3.4) / energy(heard, direct - 0.004, direct + 0.004))
      // steady sound in a room, without what comes within the first 10 ms
      val all = 16 * Math.PI * metres * metres * (1 - share) / (walls * share) * 60 / (60 + air * eyring)
      val expected = db(all * Math.pow(10, -6 * early / eyring))
      info(f"$found%.2f s for 60 dB, $sabine%.2f by Sabine, $eyring%.2f by Eyring, nowhere $off%.1f dB off a line; $loud%.1f dB over the sound itself, $expected%.1f by the formula")
      assert(found > 0.9 * eyring && found < 1.1 * sabine)
      assert(off < 4)
      assert(Math.abs(loud - expected) < 2)
    }

  test("a field has no tail, a street a short one, a tunnel rings for seconds") {
    def sides(from: Double) = Seq(box("left", AcousticMaterial.brick, Pga3dPoint(from, -2, -150), Pga3dPoint(from + 8, 10, 150)), box("right", AcousticMaterial.brick, Pga3dPoint(-from - 8, -2, -150), Pga3dPoint(-from, 10, 150)))
    val ground = Built.ground(AcousticMaterial.asphalt, y = -1.7)
    val places = Seq("field" -> Seq(ground), "street" -> (ground +: sides(8)), "tunnel" -> Built.tunnel(width = 10, height = 5, length = 300))
    val found = for (quality <- Seq(AcousticQuality.Light, AcousticQuality.Usual); (name, meshes) <- places) yield {
      val recording = recorded(quality, frames = 240) { (sound, acoustics) =>
        meshes.foreach(acoustics.add(_))
        sound.play(onePulse, Pga3dPoint(0, -1, 10), levelDb = 90)
        nothing
      }
      val direct = energy(recording, 0.525, 0.54)
      val levels = Seq(0.1, 0.5, 1.0, 1.5, 2.5).map(after => db(energy(recording, 0.5 + after, 0.6 + after) / direct))
      info(f"$quality, $name: ${levels.map(one => f"$one%.0f").mkString(", ")} dB of the sound itself for a tenth of a second, after 0.1, 0.5, 1, 1.5 and 2.5 s")
      levels
    }
    val Seq(field, street, tunnel) = found.grouped(places.size).toSeq.transpose: @unchecked
    for (levels <- field) assert(levels.max < -100)
    // by 64 times the rays 18 dB; for the few of `Light` a street rings a little too long
    for (levels <- street) assert(levels(1) < levels(0) - 12 && levels(3) < -40)
    for (levels <- tunnel) {
      // 60 dB in 3 to 4 s
      val seconds = 60 * 2 / (levels(1) - levels(4))
      assert(seconds > 3 && seconds < 4 && levels(4) > -45)
      for ((one, next) <- levels.zip(levels.tail)) assert(next < one)
    }
  }

  test("who drives through a tunnel hears it come and go without a step, and outside it is over") {
    val (hertz, speed, end) = (300.0, 30.0, 60.0)
    val sound = new SoundWorld
    scala.util.Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Headphones)) { acoustics =>
      sound.space = acoustics
      Built.tunnel(width = 10, height = 5, length = 2 * end).foreach(acoustics.add(_))
      val source = sound.play(Tones.tone(hertz), Pga3dPoint(0, 0, 0), levelDb = 90, isLooped = true)
      val seconds = 7.0
      def at(time: Double) = speed * (time - seconds / 2)
      val heard = SoundRecording.of(sound, (seconds * 60).toInt, 1.0 / 60) { (i, dt) =>
        val z = at(i / 60.0)
        source.place = Pga3dPoint(0, -0.5, z + 3)
        sound.next(dt, Placement.at(0, 0, z).pose)
      }
      val rough = Tones.roughness(heard.left, hertz, from = 0.3)
      val before = heard.levelDb(0.3, 1)
      // over what is heard in the open: echoes beside the sound itself
      val levels = Seq(-90, -75, -45, -30, -15, 0, 15, 30, 45, 70, 90).map(z => z -> (heard.levelDb(z / speed + seconds / 2 - 0.2, z / speed + seconds / 2 + 0.2) - before))
      info(f"$rough%.2f of the tone; over the open field: ${levels.map((z, level) => f"$level%.1f dB at $z").mkString(", ")}")
      assert(rough < 2.5)
      for ((z, level) <- levels if Math.abs(z) > end + 5) assert(Math.abs(level) < 1, z)
    }
  }

  test("a tone among walls has no clicks while its source drives, the listener turns, a pause comes, the view is cut and buses are turned about") {
    val hertz = 300.0
    def rough(what: String)(frame: (Int, SoundWorld, SoundSource) => Unit): Unit = {
      val sound = new SoundWorld
      scala.util.Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Headphones)) { acoustics =>
        sound.space = acoustics
        acoustics.add(Built.town, Placement.at(0, -1.7, 0))
        val source = sound.play(Tones.tone(hertz), Pga3dPoint(0, 0, 8), levelDb = 90, isLooped = true)
        val heard = SoundRecording.of(sound, 180, 1.0 / 60)((i, _) => frame(i, sound, source))
        val worst = Math.max(Tones.roughness(heard.left, hertz, from = 0.3), Tones.roughness(heard.right, hertz, from = 0.3))
        info(f"$what: $worst%.2f of the tone")
        assert(worst < 2.5)
      }
    }
    val dt = 1.0 / 60
    rough("it drives") { (i, sound, source) =>
      source.place = Pga3dPoint(0, 0, 8 + i * 0.2)
      sound.next(dt, Tones.still)
    }
    rough("the head turns")((i, sound, _) => sound.next(dt, Tones.turned(i * 0.05)))
    rough("a pause")((i, sound, _) => sound.next(if (i >= 60 && i < 90) 0 else dt, Tones.still))
    rough("a cut")((i, sound, _) => sound.next(dt, Tones.still, isCut = i == 90))
    var (cars, group) = (Option.empty[SoundBus], Option.empty[SoundBus])
    rough("its bus goes elsewhere and both are closed") { (i, sound, source) =>
      if (i == 0) {
        source.stop()
        group = Some(new SoundBus("group", sound.outside))
        cars = Some(new SoundBus("cars", sound.outside))
        group.get.gain = 2
        cars.get.gain = 0.7
        sound.play(Tones.tone(hertz), Pga3dPoint(0, 0, 8), levelDb = 90, isLooped = true, bus = cars.get)
      }
      if (i == 90) cars.get.parent = group.get
      if (i == 120) group.get.close()
      if (i == 121) cars.get.close()
      sound.next(dt, Tones.still)
    }
  }

  test("a sound behind a wall that hides it is still heard by its echoes, and a silent bus has none") {
    def level(volume: Double, isStreet: Boolean) = recorded() { (sound, acoustics) =>
      acoustics.add(box("wall", absorbing(0.03, 0), Pga3dPoint(-1, -5, 5), Pga3dPoint(1, 5, 5.2)))
      if (isStreet) acoustics.add(box("street", absorbing(0.03, 0.1), Pga3dPoint(-8, -5, -100), Pga3dPoint(-7, 20, 100)))
      val bus = new SoundBus("cars", sound.outside)
      bus.gain = volume
      sound.play(Tones.tone(hertz), Pga3dPoint(0, 0, 10), levelDb = 90, isLooped = true, bus = bus)
      nothing
    }.levelDb(0.5, 0.9)
    val (hidden, echoed) = (level(1, isStreet = false), level(1, isStreet = true))
    info(f"hidden $hidden%.1f dB, with a street $echoed%.1f")
    assert(echoed > hidden + 2 && level(0, isStreet = true) < -150)
  }

  test("two recordings in a town are the same to the bit") {
    def heard() = recorded(AcousticQuality.Finest, Ears.Headphones, frames = 90) { (sound, acoustics) =>
      acoustics.add(Built.town, Placement.at(0, -1.7, 0))
      val cars = Seq.tabulate(6)(i => sound.play(hiss(), Pga3dPoint(2, 0, 10.0 * i), levelDb = 90, isLooped = true))
      frame => for ((car, i) <- cars.zipWithIndex) car.place = Pga3dPoint(0, 0, 10.0 * i) + Pga3dVector(2, 0, frame * 0.1 * i)
    }
    val (one, other) = (heard(), heard())
    assert(one.left.sameElements(other.left) && one.right.sameElements(other.right))
  }

  for (ears <- Ears.values) test(s"$ears: near walls, echoes, tail and hum of a tunnel are on the bus that is named for them, for two ears already: with it all is as before, without it a field") {
    def drive(isWalled: Boolean, prepare: SoundWorld => Unit): SoundRecording = recorded(ears = ears, frames = 150) { (sound, acoustics) =>
      if (isWalled) tunnel(width = 10, height = 5, length = 200).foreach(acoustics.add(_))
      prepare(sound)
      val source = sound.play(hiss(), Pga3dPoint(-1, -1, 4), levelDb = 90, isLooped = true)
      i => source.place = Pga3dPoint(-1, -1, 4 + 0.1 * i)
    }
    def name(volume: Double)(sound: SoundWorld): Unit = {
      sound.echoBus = new SoundBus("walls", sound.outside)
      sound.settings = sound.settings.withVolume("walls", volume)
    }
    def apart(one: SoundRecording, other: SoundRecording): SoundRecording = new SoundRecording(one.left.zip(other.left).map(_ - _), one.right.zip(other.right).map(_ - _))

    val (all, field) = (drive(isWalled = true, _ => ()), drive(isWalled = false, _ => ()))
    val walls = apart(all, field)
    info(f"the tunnel is ${walls.levelDb(1) - field.levelDb(1)}%.1f dB over the sound itself")
    assert(walls.levelDb(1) > field.levelDb(1) - 6)
    assert(apart(drive(isWalled = true, name(1)), all).levelDb() < all.levelDb() - 120)
    assert(apart(drive(isWalled = true, name(0)), field).levelDb() < all.levelDb() - 120)
  }
}
