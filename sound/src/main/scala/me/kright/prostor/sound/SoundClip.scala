package me.kright.prostor.sound

import me.kright.prostor.sound.files.{RateChanger, SoundFile}
import me.kright.prostor.sound.mixing.Samples

import java.nio.file.{Files, Path}

/** A sound that lies in memory whole, 192 KB a second and channel. It may be played many times at once. From one place both its channels are heard together.
 *
 * @param left  at 48 kHz, the loudest it can be from -1 to 1
 * @param right the same array for a sound of one channel */
final class SoundClip(val left: Array[Float], val right: Array[Float]) {
  require(left.length == right.length && left.length > 0, s"as many samples to the left as to the right, and no fewer than one, not ${left.length} and ${right.length}")
  require(Samples.areFinite(left) && Samples.areFinite(right), "samples that are numbers: one of these is nan or infinite")

  def this(samples: Array[Float]) = this(samples, samples)

  def seconds: Double = left.length.toDouble / SoundBlock.rate

  /** The root of the mean square in its loudest tenth of a second, of both channels together. Reckoned once, 10 ms for a minute: by [[SoundClip.read]], else as it is first played. */
  lazy val loudness: Double = {
    val window = SoundBlock.rate / 10
    var sum = 0.0
    var most = 0.0
    var i = 0
    while (i < left.length) {
      sum += square(i)
      if (i >= window) sum -= square(i - window)
      most = Math.max(most, sum)
      i += 1
    }
    Math.sqrt(most / window)
  }

  private def square(i: Int): Double = {
    val both = (left(i).toDouble + right(i)) / 2
    both * both
  }
}


object SoundClip {
  /** The whole file, WAV or OGG with Vorbis, of any rate: some 10 ms for a second of music, so beside the loop. */
  def read(file: Path): SoundClip = read(Files.readAllBytes(file), file.toString)

  /** @param name for errors */
  def read(bytes: Array[Byte], name: String): SoundClip = {
    val sound = SoundFile.open(bytes, name)
    val changer = new RateChanger(sound)
    val left = Array.newBuilder[Float]
    val right = Array.newBuilder[Float]
    val pieces = (new Array[Float](4096), new Array[Float](4096))
    var count = changer.read(pieces._1, pieces._2, 0, 4096)
    while (count > 0) {
      left.addAll(pieces._1, 0, count)
      if (sound.channels == 2) right.addAll(pieces._2, 0, count)
      count = changer.read(pieces._1, pieces._2, 0, 4096)
    }
    val samples = left.result()
    if (samples.isEmpty) throw new IllegalArgumentException(s"$name: a sound without samples")
    val clip = new SoundClip(samples, if (sound.channels == 2) right.result() else samples)
    clip.loudness
    clip
  }

  /** one made by numbers
   *
   * @param value of the time in seconds: from -1 to 1 */
  def of(seconds: Double)(value: Double => Double): SoundClip = {
    require(seconds > 0, s"a sound longer than 0 s, not $seconds")
    new SoundClip(Array.tabulate(Math.max(1, (seconds * SoundBlock.rate).toInt))(i => value(i.toDouble / SoundBlock.rate).toFloat))
  }
}
