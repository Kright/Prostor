package me.kright.prostor.sound

import me.kright.prostor.sound.files.WavWriter

import java.awt.image.BufferedImage
import java.nio.file.Path

/** What two ears got, 48 000 samples a second, to be looked at by who cannot listen. */
final class SoundRecording(val left: Array[Float], val right: Array[Float]) {
  require(left.length == right.length, s"as many samples to the left as to the right, not ${left.length} and ${right.length}")

  def seconds: Double = left.length.toDouble / SoundBlock.rate

  /** The strongest tone in the 85 ms around that time, in hertz: a lone one is right to 0.02 %. */
  def toneAt(second: Double): Double = Spectrum.strongest(both, centre(second))

  /** The mean of both ears over a time, in decibels under the full output: a tone that fills it has -3. */
  def levelDb(from: Double = 0, to: Double = seconds): Double = {
    val (first, end) = samplesIn(from, to)
    val sum = Iterator.range(first, end).map(i => left(i).toDouble * left(i) + right(i).toDouble * right(i)).sum
    10 * Math.log10(sum / (2.0 * (end - first)))
  }

  /** [[levelDb]] of what lies between two frequencies, in hertz: bands side by side add up, by their powers, to all of it. */
  def bandDb(low: Double, high: Double, from: Double = 0, to: Double = seconds): Double = {
    require(0 <= low && low < high, s"a band from low to high, not from $low to $high Hz")
    val (first, end) = samplesIn(from, to)
    10 * Math.log10((Spectrum.meanSquare(left, first, end, low, high) + Spectrum.meanSquare(right, first, end, low, high)) / 2)
  }

  /** the highest sample of both ears */
  def peak: Double = Iterator.range(0, left.length).map(i => Math.max(Math.abs(left(i)), Math.abs(right(i)))).maxOption.getOrElse(0f).toDouble

  /** Time to the right, 5 ms a pixel, 30 Hz to 20 kHz upwards by octaves, dark for -100 dB and bright for the full output. */
  def spectrogram(height: Int = 480): BufferedImage = Spectrum.picture(both, height)

  /** floats of 32 bits, two channels */
  def writeWav(file: Path): Unit = WavWriter.write(file, left, right)

  private lazy val both = Array.tabulate(left.length)(i => (left(i) + right(i)) / 2)

  private def samplesIn(from: Double, to: Double): (first: Int, end: Int) = {
    val first = Math.max(0, (from * SoundBlock.rate).toInt)
    val end = Math.min(left.length, (to * SoundBlock.rate).toInt)
    require(first < end, s"a time within the $seconds s of the recording, not $from to $to")
    (first, end)
  }

  private def centre(second: Double): Int = (second * SoundBlock.rate).toInt
}


object SoundRecording {
  /** The mixer without a device, by the clock of its samples: the same to the bit from run to run, and some hundred times faster than it sounds.
   *
   * @param frame gets the number of the frame and `dt`; it moves things and ends with [[SoundWorld.next]] */
  def of(sound: SoundWorld, frames: Int, dt: Double)(frame: (Int, Double) => Unit): SoundRecording = {
    require(frames > 0 && dt > 0, s"more than 0 frames of more than 0 s, not $frames of $dt")
    val (tables, mixer) = sound.attach(isRecorded = true)
    try {
      val blocks = Math.round(frames * dt / SoundBlock.seconds).toInt
      val (left, right) = (new Array[Float](blocks * SoundBlock.frames), new Array[Float](blocks * SoundBlock.frames))
      val block = new Array[Float](2 * SoundBlock.frames)
      var done = 0
      for (i <- 0 until frames) {
        tables.recorded = i * dt
        frame(i, dt)
        while (done < blocks && done * SoundBlock.seconds < (i + 1) * dt - 1e-9) {
          sound.decode()
          mixer.mix((done + 1) * SoundBlock.seconds, block)
          for (k <- 0 until SoundBlock.frames) {
            left(done * SoundBlock.frames + k) = block(2 * k)
            right(done * SoundBlock.frames + k) = block(2 * k + 1)
          }
          done += 1
        }
      }
      new SoundRecording(left, right)
    } finally sound.detach()
  }
}
