package me.kright.prostor.sound.device

import me.kright.prostor.sound.SoundBlock
import org.scalatest.funsuite.AnyFunSuite

class SoundReserveSuite extends AnyFunSuite {
  private val look = SoundBlock.seconds / 2

  /** looks without a delay for so many seconds */
  private def rest(reserve: SoundReserve, seconds: Double): Int = {
    for (_ <- 0 until (seconds / look).toInt) reserve.next(look, 0.00001)
    reserve.blocks
  }

  test("at rest it stays at its least, and three short delays a second change nothing") {
    val reserve = new SoundReserve
    for (_ <- 0 until 60) {
      for (_ <- 0 until 3) assert(reserve.next(look + 0.003, 0.003) == SoundReserve.least)
      assert(rest(reserve, 1) == SoundReserve.least && reserve.longest == 0)
    }
  }

  test("six short delays at once tell that the processor is shared: it grows before a long one comes, and to no more for a hundred of them") {
    val reserve = new SoundReserve
    val grown = for (_ <- 0 until 100) yield {
      rest(reserve, 0.01)
      reserve.next(look + 0.003, 0.003)
    }
    assert(grown.take(6) == Seq(2, 2, 2, 2, 2, 5) && grown.last == 5 && reserve.longest == 0.003)
  }

  test("a delay leaves a reserve that the same one and one a third longer do not empty, up to 12 blocks") {
    for (delay <- Seq(0.006, 0.009, 0.014, 0.020, 0.030, 0.038)) {
      val blocks = new SoundReserve().next(look + delay, delay)
      assert(blocks * SoundBlock.seconds > delay * 4 / 3, s"$blocks blocks after $delay s")
    }
    assert(new SoundReserve().next(0.5, 0.5) == SoundReserve.most)
    assert(new SoundReserve().next(Double.PositiveInfinity, Double.PositiveInfinity) == SoundReserve.most)
  }

  test("after 20 s without a delay it gives back a block a second, one by one, down to its least") {
    val reserve = new SoundReserve
    reserve.next(look + 0.030, 0.030)
    val full = reserve.blocks
    assert(full == 10 && rest(reserve, 19.9) == full)
    val back = for (_ <- 0 until 9) yield rest(reserve, 1)
    assert(back == Seq(9, 8, 7, 6, 5, 4, 3, 2, 2) && reserve.longest == 0)
  }

  test("a delay that needs as much keeps it, a shorter one lets it go down to what that needs") {
    val same, shorter = new SoundReserve
    for (reserve <- Seq(same, shorter)) reserve.next(look + 0.030, 0.030)
    for (_ <- 0 until 10) {
      rest(same, 15)
      same.next(look + 0.030, 0.030)
      rest(shorter, 15)
      shorter.next(look + 0.010, 0.010)
    }
    assert(same.blocks == 10 && shorter.blocks == 4)
  }

  test("a clock that jumps, back or by hours, and what is no number leave a reserve within its bounds, and it goes on") {
    val reserve = new SoundReserve
    for (odd <- Seq(Double.NaN, -1.0, -1e9, Double.NegativeInfinity, 1e9, Double.PositiveInfinity, 0.0); late <- Seq(Double.NaN, -1e9, 0.0, 1e9)) {
      val blocks = reserve.next(odd, late)
      assert(blocks >= SoundReserve.least && blocks <= SoundReserve.most, s"$odd s, $late s late")
    }
    assert(rest(reserve, 40) == SoundReserve.least)
    assert(reserve.next(look + 0.030, 0.030) == 10)
  }
}
