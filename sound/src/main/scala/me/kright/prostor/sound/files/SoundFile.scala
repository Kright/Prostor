package me.kright.prostor.sound.files

import me.kright.prostor.sound.SoundDecoder

private[sound] object SoundFile {
  def open(bytes: Array[Byte], name: String): SoundDecoder = {
    val file = new String(bytes, 0, Math.min(4, bytes.length), "ISO-8859-1") match {
      case "RIFF" => new WavFile(bytes, name)
      case "OggS" => new VorbisFile(bytes, name)
      case _ => throw new IllegalArgumentException(s"$name is neither WAV nor OGG")
    }
    check(file, name)
    file
  }

  def check(sound: SoundDecoder, name: String): Unit = {
    if (sound.channels < 1 || sound.channels > 2) throw new IllegalArgumentException(s"$name has ${sound.channels} channels; there may be one or two")
    if (sound.rate < 4000 || sound.rate > 384_000) throw new IllegalArgumentException(s"$name has ${sound.rate} samples a second; there may be 4000 to 384 000")
  }
}
