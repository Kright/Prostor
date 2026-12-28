package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, Spectrum}
import org.scalatest.funsuite.AnyFunSuite

class SincReaderSuite extends AnyFunSuite {
  /** as it is heard from what comes at 30 m/s */
  private def read(hertz: Double): Array[Float] = {
    val ring = new DelayRing(1 << 16)
    val block = new Array[Float](SoundBlock.frames)
    for (k <- 0 until 200) {
      for (i <- block.indices) block(i) = Math.sin(2 * Math.PI * hertz * (k * block.length + i) / SoundBlock.rate).toFloat
      ring.write(block, k * block.length, from = 1, to = 1)
    }
    val step = 1 / (1 - 30 / 343.2)
    val all = new Array[Float](30 * block.length)
    for (k <- 0 until 30) {
      SincReader.read(ring, from = 1000.3 + k * step * block.length, step, block)
      System.arraycopy(block, 0, all, k * block.length, block.length)
    }
    all
  }

  test("what is read between samples has no false tones over -65 dB up to 12 kHz, and is as loud within 0.3 dB") {
    for (hertz <- Seq(1000.0, 4000.0, 8000.0, 12_000.0)) {
      val heard = read(hertz)
      val falseDb = Spectrum.falseDb(heard, centre = heard.length / 2)
      val lossDb = 10 * Math.log10(2 * heard.map(sample => sample.toDouble * sample).sum / heard.length)
      info(f"$hertz%.0f Hz: $falseDb%.0f dB, $lossDb%.2f dB")
      assert(falseDb < -65 && Math.abs(lossDb) < 0.3)
    }
  }
}
