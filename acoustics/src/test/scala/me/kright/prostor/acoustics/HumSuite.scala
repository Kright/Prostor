package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.PhononSimulator.speed
import me.kright.prostor.sound.{SoundBlock, SpaceListener}
import org.scalatest.funsuite.AnyFunSuite

class HumSuite extends AnyFunSuite {
  /** a box with its middle at the origin */
  private def room(length: Double, width: Double, height: Double, rate: Double, turn: Double = 0): Array[Double] = {
    val told = new Array[Double](Hum.numbers)
    told(Hum.closure) = 1
    told(Hum.rate) = rate
    told(Hum.turn) = turn
    told(Hum.length) = length
    told(Hum.width) = width
    told(Hum.height) = height
    told
  }

  /** Pressures of the hum alone.
   *
   * @param source x, y, z, whose sound is told as it is a metre away
   * @param told   for each block */
  private def heard(seconds: Double, source: (Double, Double, Double), ear: (Double, Double, Double), told: Double => Array[Double])(sound: Double => Double): Array[Double] = {
    val place = new EchoPlace
    place.begin()
    place.x = source._1
    place.y = source._2
    place.z = source._3
    val listener = new SpaceListener
    listener.x = ear._1
    listener.y = ear._2
    listener.z = ear._3
    listener.left = new Array[Float](SoundBlock.frames)
    listener.right = new Array[Float](SoundBlock.frames)
    listener.from = 1
    listener.to = 1
    val hum = new Hum(Array(place))
    Array.range(0, Math.round(seconds / SoundBlock.seconds).toInt).flatMap { block =>
      for (i <- place.input.indices) place.input(i) = sound((block * SoundBlock.frames + i) / SoundBlock.rate.toDouble).toFloat
      java.util.Arrays.fill(listener.left, 0f)
      java.util.Arrays.fill(listener.right, 0f)
      hum.follow(told(block * SoundBlock.seconds))
      hum.addTo(listener, isKnown = true)
      assert(listener.left.sameElements(listener.right))
      // each ear has √½ of what is heard from ahead
      listener.left.map(_ * Math.sqrt(2))
    }
  }

  private def peak(samples: Array[Double], from: Double, to: Double): Double =
    samples.slice((from * SoundBlock.rate).toInt, (to * SoundBlock.rate).toInt).map(Math.abs).max

  private def tone(hertz: Double)(time: Double): Double = Math.sin(2 * Math.PI * hertz * time)

  test("a box hums at its own tones, as loud as the formula says, and dies away as it is told") {
    val (length, width, height, rate) = (4.0, 2.3, 2.4, 12.0)
    val told = room(length, width, height, rate)
    val first = speed / (2 * length)
    // in two corners all of it: 4πc² · 2 / (V ω λ), but so small a box is held at 18 dB
    val corners = ((length / 2, 0.0, 0.0), (-length / 2, 0.0, 0.0))
    def loud(hertz: Double) = peak(heard(3, corners._1, corners._2, _ => told)(tone(hertz)), 2, 3)
    val (at, under, over) = (loud(first), loud(first * 0.7), loud(first * 1.3))
    info(f"$first%.1f Hz: $at%.2f, under it $under%.2f, over it $over%.2f")
    assert(at > 5 && at <= 8.1 && under < at / 2 && over < at / 2)

    val stopped = heard(3, corners._1, corners._2, _ => told)(time => if (time < 2) tone(first)(time) else 0)
    val lost = 20 * Math.log10(peak(stopped, 2.05, 2.1) / peak(stopped, 2.25, 2.3)) / 0.2
    val strongest = 4 * Math.PI * speed * speed * 2 / (length * width * height * 2 * Math.PI * first)
    val expected = 10 / Math.log(10) * Math.max(rate, strongest / 8)
    info(f"it loses $lost%.0f dB a second, by the formula $expected%.0f")
    assert(Math.abs(lost / expected - 1) < 0.15)
  }

  test("a tube hums across itself, by its width and its height, wherever along it one is") {
    val (width, height, rate) = (10.0, 5.0, 4.0)
    val told = room(length = 500, width, height, rate)
    for ((name, hertz, isHeardBy) <- Seq(("across", speed / width, (0.0, -1.5, 0.0)), ("up", speed / (2 * height), (0.0, -2.4, 2.5)))) {
      val found = Seq(3.0, 60.0).map(along => peak(heard(5, (along, -2.4, isHeardBy._3), isHeardBy, _ => told)(tone(hertz)), 4, 5))
      info(f"$name, $hertz%.0f Hz: ${found.map(one => f"${20 * Math.log10(one)}%.1f").mkString(" and ")} dB over the sound a metre away")
      assert(found.forall(_ > 1.5) && Math.abs(found(0) / found(1) - 1) < 0.05)
    }
  }

  test("a tone is not heard where it stands still, and a turned box is as the box") {
    val (length, width, height) = (6.0, 3.0, 2.4)
    val first = speed / (2 * length)
    def loud(told: Array[Double], source: (Double, Double, Double), ear: (Double, Double, Double)) = peak(heard(3, source, ear, _ => told)(tone(first)), 2, 3)
    val told = room(length, width, height, rate = 12)
    val (aside, middle) = (loud(told, (2.9, 0, 0), (-2.5, 0, 0)), loud(told, (2.9, 0, 0), (0, 0, 0)))
    // a quarter from x to z
    val turned = loud(room(length, width, height, rate = 12, turn = Math.PI / 2), (0, 0, 2.9), (0, 0, -2.5))
    assert(middle < aside / 10)
    assert(Math.abs(turned / aside - 1) < 1e-3)
  }

  test("who leaves takes no hum along, and it does not click") {
    val (open, closed) = (new Array[Double](Hum.numbers), room(length = 100, width = 10, height = 5, rate = 4))
    val hertz = 34.0
    val found = heard(6, (0, -2, 0), (0, -2, 1), time => if (time > 1 && time < 3) closed else open)(tone(hertz))
    val loudest = peak(found, 0, 6)
    val bend = found.sliding(3).map(of => Math.abs(of(0) - 2 * of(1) + of(2))).max
    info(f"$loudest%.2f of the sound, a second after it ${peak(found, 4, 4.1)}%.5f; from sample to sample it bends by ${20 * Math.log10(bend / loudest)}%.0f dB of itself")
    assert(loudest > 1 && peak(found, 0, 0.9) == 0 && peak(found, 4, 6) < loudest / 1000)
    // what a tone of 100 Hz does
    assert(bend / loudest < Math.pow(2 * Math.PI * 100 / SoundBlock.rate, 2))
  }
}
