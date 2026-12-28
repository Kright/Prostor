package me.kright.prostor.sound

import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import java.nio.{ByteBuffer, ByteOrder}
import scala.util.Using

class SoundFileSuite extends AnyFunSuite {
  private def ogg: Array[Byte] = Using.resource(getClass.getResourceAsStream("two-tones.ogg").nn)(_.readAllBytes)

  /** a tone of 440 Hz, the same in each channel */
  private def wav(rate: Int, bits: Int, channels: Int = 1, kind: Int = 1, isExtensible: Boolean = false, saysLonger: Boolean = false): Array[Byte] = {
    val frames = rate / 2
    val step = bits / 8 * channels
    val format = if (isExtensible) 40 else 16
    val bytes = ByteBuffer.allocate(28 + format + 10 + frames * step).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".getBytes).putInt(0).put("WAVE".getBytes)
    bytes.put("LIST".getBytes).putInt(1).put(7.toByte).put(0.toByte)
    bytes.put("fmt ".getBytes).putInt(format).putShort((if (isExtensible) 0xfffe else kind).toShort).putShort(channels.toShort).putInt(rate).putInt(rate * step).putShort(step.toShort).putShort(bits.toShort)
    if (isExtensible) bytes.putShort(22.toShort).putShort(bits.toShort).putInt(0).putShort(kind.toShort).put(new Array[Byte](14))
    bytes.put("data".getBytes).putInt(if (saysLonger) Int.MaxValue else frames * step)
    for (i <- 0 until frames; _ <- 0 until channels) {
      val value = 0.5 * Math.sin(2 * Math.PI * 440 * i / rate)
      (kind, bits) match {
        case (3, 32) => bytes.putFloat(value.toFloat)
        case (3, _) => bytes.putDouble(value)
        case (_, 8) => bytes.put((128 + 127 * value).toByte)
        case (_, 16) => bytes.putShort((32767 * value).toShort)
        case (_, 24) =>
          val whole = (8388607 * value).toInt
          bytes.put(whole.toByte).put((whole >> 8).toByte).put((whole >> 16).toByte)
        case _ => bytes.putInt((Int.MaxValue * value).toInt)
      }
    }
    java.util.Arrays.copyOf(bytes.array, bytes.position)
  }

  private def assertTone(clip: SoundClip, seconds: Double = 0.5, tolerance: Double = 1e-3): Unit = {
    assert(Math.abs(clip.seconds - seconds) < 1e-3)
    val worst = (2000 until 20_000).map(i => Math.abs(clip.left(i) - 0.5 * Math.sin(2 * Math.PI * 440 * i / 48000))).max
    assert(worst < tolerance)
  }

  test("WAV of every kind and rate is the same tone at 48 kHz") {
    assertTone(SoundClip.read(wav(48000, 8), "8 bits"), tolerance = 0.02)
    for (bits <- Seq(16, 24, 32)) assertTone(SoundClip.read(wav(48000, bits), s"$bits bits"))
    for (bits <- Seq(32, 64)) assertTone(SoundClip.read(wav(48000, bits, kind = 3), s"floats of $bits bits"))
    for (rate <- Seq(8000, 22050, 44100, 96000, 192000)) assertTone(SoundClip.read(wav(rate, 16, channels = 2), s"$rate"))
    assertTone(SoundClip.read(wav(44100, 24, isExtensible = true), "extensible"))
    assertTone(SoundClip.read(wav(48000, 16, saysLonger = true), "broken off"))
  }

  test("a file of one channel has one array, a file of two has two") {
    val mono = SoundClip.read(wav(44100, 16), "mono")
    assert(mono.left eq mono.right)
    val stereo = SoundClip.read(ogg, "two-tones.ogg")
    val both = new SoundRecording(stereo.left, stereo.left)
    val other = new SoundRecording(stereo.right, stereo.right)
    assert(Math.abs(both.toneAt(0.5) - 440) < 0.2 && Math.abs(other.toneAt(0.5) - 660) < 0.2)
    assert(Math.abs(stereo.seconds - 1) < 0.01)
  }

  test("a stream sounds as the clip of the same file, and in a loop it goes on") {
    val clip = SoundClip.read(ogg, "two-tones.ogg")
    val sound = new SoundWorld
    val heard = SoundRecording.of(sound, frames = 90, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 0) sound.playFlat(SoundStream.of(ogg, "two-tones.ogg"), gain = 0.5)
      sound.next(dt, still)
    }
    assert((0 until clip.left.length).forall(i => Math.abs(heard.left(i + 143) - 0.5f * clip.left(i)) < 1e-6))
    assert(heard.levelDb(1.1, 1.4) == Double.NegativeInfinity)

    val looped = new SoundWorld
    val again = SoundRecording.of(looped, frames = 180, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 0) looped.playFlat(SoundStream.of(wav(44100, 16), "wav"), isLooped = true)
      looped.next(dt, still)
    }
    assert(Math.abs(again.levelDb(2, 2.9) - again.levelDb(0.1, 0.4)) < 0.05)
    // 220 waves fit into the half second, so its end meets its beginning
    assert(roughness(again.left, 440, from = 0.05) < 1.1)
  }

  test("a recording is written as a WAV that is read as it was") {
    val file = Files.createTempFile("prostor", ".wav").nn
    try {
      new SoundRecording(tone(440).left, tone(660).left).writeWav(file)
      val back = SoundClip.read(file)
      assert(back.left.sameElements(tone(440).left) && back.right.sameElements(tone(660).left))
    } finally Files.delete(file)
  }

  test("what is no sound is refused with its name and what may be there") {
    def refusal(bytes: Array[Byte]): String = intercept[IllegalArgumentException](SoundClip.read(bytes, "bell")).getMessage.nn
    assert(refusal("hello".getBytes) == "bell is neither WAV nor OGG")
    assert(refusal(wav(48000, 16, channels = 6)).startsWith("bell has 6 channels"))
    assert(refusal(wav(48000, 16, kind = 2)).startsWith("bell: samples of 16 bits of the kind 2"))
    assert(refusal(ogg.take(200)).startsWith("bell is not a Vorbis"))
    assert(refusal("RIFF1234WAVE".getBytes) == "bell: a WAV without its part \"fmt \"")
  }

  test("an OGG with one byte changed is refused or ends before it, and one that was cut short is read as far as it goes") {
    val random = new scala.util.Random(1)
    for (_ <- 0 until 500) {
      val bytes = ogg
      val at = random.nextInt(bytes.length)
      bytes(at) = (bytes(at) ^ (1 + random.nextInt(255))).toByte
      assert(scala.util.Try(SoundClip.read(bytes, "bell")).toOption.forall(_.seconds < 1.01), at)
    }
    for (length <- 4 until ogg.length by 97) scala.util.Try(SoundClip.read(ogg.take(length), "bell")).foreach(clip => assert(clip.seconds < 1.01))
    val damaged = ogg
    damaged(150) = (damaged(150) ^ 1).toByte
    assert(intercept[IllegalArgumentException](SoundClip.read(damaged, "bell")).getMessage.nn.startsWith("bell is damaged"))
  }

  test("a clip is as loud as its loudest tenth of a second") {
    val clip = SoundClip.of(1)(t => if (t > 0.5 && t < 0.6) 0.5 else 0.01)
    assert(Math.abs(clip.loudness - 0.5) < 1e-3)
    assert(new SoundClip(new Array[Float](10)).loudness == 0)
  }
}
