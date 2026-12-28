package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.acoustics.HeadProbe.{db, directions, power}
import me.kright.prostor.sound.TwoSpeakers
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scala.compiletime.uninitialized

/** What a listener can tell by the head, in numbers. */
class HeadSuite extends AnyFunSuite, BeforeAndAfterAll {
  private var usual, light: AcousticWorld = uninitialized
  private val (left, ahead, above) = (Pga3dVector(1, 0, 0), Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0))

  override def beforeAll(): Unit = {
    usual = new AcousticWorld(AcousticQuality.Usual, Ears.Headphones)
    light = new AcousticWorld(AcousticQuality.Light, Ears.Headphones)
  }

  override def afterAll(): Unit = {
    usual.close()
    light.close()
  }

  test("the ear at the side of a sound gets it earlier, by the time that a wave needs around a head") {
    for ((name, world) <- Seq("Usual" -> usual, "Light" -> light); degrees <- Seq(-90, -45, -20, 0, 20, 45, 90)) {
      val angle = Math.toRadians(degrees)
      val lag = HeadProbe(world, left * Math.sin(angle) + ahead * Math.cos(angle)).lag(hertz = 1000) * 1e6
      // long waves around a ball: Kuhn, 1977
      val ofBall = 3 * 0.0875 / 343 * Math.sin(angle) * 1e6
      info(f"$name: $degrees° to the left, the right ear is later by $lag%.0f µs, by $ofBall%.0f at a ball")
      assert(Math.abs(lag - ofBall) < 80)
    }
  }

  test("the ear at the side of a sound gets it louder, the more so the higher it is, and never the other way round in the bass") {
    def louder(from: Double, to: Double, side: Double): Double = {
      val heard = HeadProbe(usual, left * side)
      val sides = heard.ears.map(ear => db(power(ear, from, to)))
      (sides(0) - sides(1)) * side
    }
    for (side <- Seq(1.0, -1.0)) {
      val (bass, middle, high) = (louder(60, 250, side), louder(500, 1500, side), louder(3000, 10000, side))
      info(f"${if (side > 0) "left" else "right"}: $bass%.1f dB in the bass, $middle%.1f in the middle, $high%.1f high up")
      assert(bass > 0 && bass < 3 && middle > 3 && middle < 12 && high > 15 && high < 35)
    }
  }

  test("ahead, behind and above are as loud and sound otherwise, which two speakers do not tell") {
    def octaves(heard: HeadProbe): Seq[Double] = for (i <- 0 until 12; from = 1000 * Math.pow(2, i / 3.0)) yield db(power(heard.left, from, from * Math.pow(2, 1 / 3.0)))
    def difference(one: Pga3dVector, other: Pga3dVector, space: me.kright.prostor.sound.SoundSpace): Double = {
      val both = octaves(HeadProbe(space, one)).zip(octaves(HeadProbe(space, other))).map(_ - _)
      Math.sqrt(both.map(d => d * d).sum / both.size)
    }
    for ((name, one, other) <- Seq(("ahead and behind", ahead, -ahead), ("ahead and above", ahead, above), ("behind and above", -ahead, above))) {
      val byHead = difference(one, other, usual)
      info(f"$name: $byHead%.1f dB a third of an octave between 1 and 16 kHz")
      assert(byHead > 3 && difference(one, other, TwoSpeakers) < 0.01)
    }
  }

  test("the head is as loud as two speakers: on the mean to 0.1 dB, from each direction to 3, and in the bass to 1") {
    for ((name, world) <- Seq("Usual" -> usual, "Light" -> light)) {
      def over(from: Double, to: Double): Seq[Double] = directions.map(direction => HeadProbe(world, direction).ears.map(power(_, from, to)).sum)
      val all = over(100, 10000)
      val mean = db(all.sum / all.size)
      val bass = over(40, 200).map(db)
      info(f"$name: mean $mean%.2f dB, from ${db(all.min)}%.1f to ${db(all.max)}%.1f; bass from ${bass.min}%.1f to ${bass.max}%.1f")
      assert(Math.abs(mean) < 0.1 && all.forall(one => Math.abs(db(one)) < 3) && bass.forall(one => Math.abs(one) < 1))
    }
  }

  test("within 25 cm a sound goes over to the middle of the head, and what is nowhere is there too") {
    val near = Seq(0.25, 0.2, 0.1, 0.0).map(metres => HeadProbe(usual, left, metres).ears.map(ear => db(power(ear, 500, 5000))))
    val differences = near.map(ears => ears(0) - ears(1))
    info(differences.map(d => f"$d%.1f dB").mkString(", "))
    assert(differences.sliding(2).forall(pair => pair(0) > pair(1)) && Math.abs(differences.last) < 0.01)
    for (nowhere <- Seq(Pga3dVector(0, 0, 0), Pga3dVector(Double.NaN, 0, 0)); world <- Seq(usual, light)) {
      val heard = HeadProbe(world, nowhere)
      assert(heard.ears.forall(ear => Math.abs(ear(64) - Math.sqrt(0.5)) < 1e-3))
    }
  }

  test("Ears.Speakers is two speakers to the bit") {
    val world = new AcousticWorld(AcousticQuality.Usual, Ears.Speakers)
    try for (direction <- directions.take(20)) {
      val (one, other) = (HeadProbe(world, direction), HeadProbe(TwoSpeakers, direction))
      assert(one.left.sameElements(other.left) && one.right.sameElements(other.right))
    } finally world.close()
  }
}
