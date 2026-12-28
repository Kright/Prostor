package me.kright.prostor.examples

import me.kright.prostor.sound.{SoundBlock, SoundClip, SoundRecording}

import java.nio.file.{Files, Path}

/** Sounds made by numbers, so that nobody has to be asked for them. */
object MadeSounds {
  /** struck once and nearly still after its two seconds: a loop of it strikes again and again */
  def bell(): SoundClip = {
    val tones = Vector((0.5, 0.3, 1.5), (1.0, 0.5, 2.0), (1.19, 0.4, 2.5), (1.5, 0.25, 3.0), (2.0, 0.35, 3.0), (2.74, 0.2, 5.0), (3.76, 0.12, 8.0), (5.4, 0.08, 12.0))
    SoundClip.of(seconds = 2) { t =>
      val ringing = tones.map((share, loudness, decay) => loudness * Math.exp(-decay * t) * Math.sin(2 * Math.PI * 520 * share * t)).sum
      0.4 * ringing * Math.min(1, t / 0.002) * Math.min(1, (2 - t) / 0.05)
    }
  }

  /** two tones in turn, each of a few overtones; its end meets its beginning */
  def siren(): SoundClip = SoundClip.of(seconds = 1.2) { t =>
    val hertz = if (t < 0.6) 440 else 585
    val inside = t % 0.6
    val tone = (1 to 6).map(k => Math.sin(2 * Math.PI * hertz * k * t) / k).sum
    0.4 * tone * Math.min(1, Math.min(inside, 0.6 - inside) / 0.01)
  }

  /** a small motor and its propeller: a hum with a hiss in each of its beats, for above and behind are told by what is high */
  def plane(): SoundClip = {
    val beats = 85
    val random = new java.util.Random(1)
    val noise = Array.fill(SoundBlock.rate)(random.nextGaussian())
    SoundClip.of(seconds = 1) { t =>
      val beat = beats * t % 1
      val hum = (1 to 16).map(k => Math.sin(2 * Math.PI * beats * k * t) / k).sum
      0.25 * hum + 0.12 * noise((t * SoundBlock.rate).round.toInt % noise.length) * (0.25 + Math.exp(-5 * beat) * Math.min(1, beat / 0.05))
    }
  }

  /** of something that drives: a hum, and the hiss of its tyres */
  def motor(hertz: Int): SoundClip = {
    val random = new java.util.Random(hertz)
    var low = 0.0
    val hiss = Array.fill(SoundBlock.rate) {
      low += 0.2 * (random.nextGaussian() - low)
      low
    }
    SoundClip.of(seconds = 1) { t =>
      val hum = (1 to 20).map(k => Math.sin(2 * Math.PI * hertz * k * t + k * k) / k).sum
      0.2 * hum + 0.35 * hiss((t * SoundBlock.rate).round.toInt % hiss.length)
    }
  }

  /** a hammer on a plank every second and a half, short, so that what comes after it is the place */
  def knock(): SoundClip = {
    val random = new java.util.Random(1)
    SoundClip.of(seconds = 1.5) { t =>
      val ringing = Math.sin(2 * Math.PI * 740 * t) + 0.7 * Math.sin(2 * Math.PI * 1630 * t) + 0.5 * Math.sin(2 * Math.PI * 3100 * t)
      if (t > 0.2) 0 else 0.35 * Math.min(1, t / 0.0005) * (ringing * Math.exp(-t / 0.012) + random.nextGaussian() * Math.exp(-t / 0.004))
    }
  }

  /** eight bars of plucked chords */
  def music(): SoundClip = {
    val chords = Vector(Vector(0, 4, 7, 12), Vector(-3, 0, 4, 9), Vector(-7, 0, 5, 9), Vector(-5, 2, 7, 11))
    val note = 0.25
    def plucked(number: Int, t: Double): Double = {
      val chord = chords(number / 16 % chords.size)
      val hertz = 261.6 * Math.pow(2, chord(Vector(0, 1, 2, 3, 2, 1, 3, 2)(number % 8)) / 12.0)
      (1 to 4).map(k => Math.exp(-3 * k * t) * Math.sin(2 * Math.PI * hertz * k * t) / (k * k)).sum
    }
    SoundClip.of(seconds = 32) { t =>
      val number = (t / note).toInt
      0.15 * Math.min(1, (32 - t) / 0.05) * (0 to 3).filter(back => number >= back).map(back => plucked(number - back, t - (number - back) * note)).sum
    }
  }

  /** [[music]] in a file that goes with the program */
  def writeMusic(): Path = {
    val file = Files.createTempFile("prostor-music", ".wav").nn
    file.toFile.deleteOnExit()
    val made = music()
    new SoundRecording(made.left, made.right).writeWav(file)
    file
  }
}
