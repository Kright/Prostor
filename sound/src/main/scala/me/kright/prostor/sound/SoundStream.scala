package me.kright.prostor.sound

import me.kright.prostor.sound.files.{RateChanger, SoundFile}

import java.nio.file.{Files, Path}

/** A long sound that is decoded while it plays, 700 KB beside what its decoder needs. It is played once, by [[SoundWorld.playFlat]].
 *
 * @param decoder from there on it belongs to the stream, which also closes it; that of one that is never played is closed by who made it */
final class SoundStream(decoder: SoundDecoder) {
  SoundFile.check(decoder, decoder.getClass.getSimpleName)

  /** 1.4 s: the thread that decodes may sleep so long */
  private val size = 1 << 16
  private val left = new Array[Float](size)
  private val right = new Array[Float](size)
  private val changer = new RateChanger(decoder)
  /** samples since the beginning: the one is written by who decodes, the other by who mixes */
  @volatile private var written = 0L
  @volatile private var taken = 0L
  @volatile private var isWhole = false
  /** samples from its beginning to its beginning, 0 as long as that has not come round */
  @volatile private[sound] var round = 0.0
  @volatile private var failure: Throwable | Null = null

  /** by the last thread that decodes, or by the loop where there is none */
  @volatile private[sound] var isClosed = false

  /** What its decoder has thrown: the sound has ended there. From any thread. */
  def fault: Throwable | Null = failure

  private[sound] var isPlayed = false

  /** before any other thread sees it */
  private[sound] def begin(isLooped: Boolean): Unit = {
    require(!isPlayed, "a stream that has not been played: open its file again")
    isPlayed = true
    changer.isLooped = isLooped
    // what the thread needs to wake up
    fill(SoundBlock.rate / 5)
  }

  /** by who decodes, one thread at a time */
  private[sound] def fill(most: Int = size): Unit = if (!isWhole) {
    try decode(most) catch { case e: Throwable =>
      failure = e
      isWhole = true
    }
    if (isWhole) close()
  }

  /** by who decodes: nothing more is wanted */
  private[sound] def close(): Unit = if (!isClosed) {
    try decoder.close() catch { case e: Throwable => if (failure == null) failure = e }
    isClosed = true
  }

  private def decode(most: Int): Unit = {
    var room = Math.min(most, size - (written - taken).toInt)
    while (room >= SoundStream.piece && !isWhole) {
      val at = (written & (size - 1)).toInt
      val asked = Math.min(SoundStream.piece, size - at)
      val count = changer.read(left, right, at, asked)
      // before `written`: who mixes takes nothing of the next round without knowing it
      round = changer.round
      written += count
      isWhole = count < asked
      room -= count
    }
  }

  /** @return how many samples there were: fewer than asked for at the end, and where the thread that decodes is late */
  private[sound] def take(outLeft: Array[Float], outRight: Array[Float]): Int = {
    val count = Math.min(outLeft.length, written - taken).toInt
    val at = (taken & (size - 1)).toInt
    val first = Math.min(count, size - at)
    System.arraycopy(left, at, outLeft, 0, first)
    System.arraycopy(right, at, outRight, 0, first)
    System.arraycopy(left, 0, outLeft, first, count - first)
    System.arraycopy(right, 0, outRight, first, count - first)
    taken += count
    count
  }

  /** all of it has been taken */
  private[sound] def hasEnded: Boolean = isWhole && taken == written
}


object SoundStream {
  private inline val piece = 4096

  /** WAV or OGG with Vorbis, of any rate. The file is read here, whole, and decoded later. */
  def open(file: Path): SoundStream = of(Files.readAllBytes(file), file.toString)

  /** @param name for errors */
  def of(bytes: Array[Byte], name: String): SoundStream = new SoundStream(SoundFile.open(bytes, name))
}
