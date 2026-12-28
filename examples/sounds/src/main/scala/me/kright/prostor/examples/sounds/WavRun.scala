package me.kright.prostor.examples.sounds

import me.kright.prostor.acoustics.{AcousticMesh, AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.sound.{SoundRecording, SoundWorld}

import java.nio.file.Path
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** `--wav <file>` among the options of a demo: a scripted drive or flight goes into that file as it is heard, and its spectrogram beside it, without a window, a card and a device. `headphones` is for them and not for loudspeakers.
 *
 * @param words the other options */
final class WavRun(file: Path, ears: Ears, val words: ArraySeq[String]) {
  /** @param walls of the place, if it has any */
  def write(record: SoundWorld => SoundRecording, walls: AcousticMesh | Null = null): Unit = Using.resource(new AcousticWorld(AcousticQuality.Finest, ears)) { acoustics =>
    val world = new SoundWorld
    world.space = acoustics
    if (walls != null) acoustics.add(walls)
    val recording = record(world)
    recording.writeWav(file)
    ImageIO.write(recording.spectrogram(), "png", Path.of(s"$file.png").toFile)
    println(f"$file: ${recording.seconds}%.0f s, ${recording.levelDb()}%.1f dB, peak ${recording.peak}%.2f; $file.png is its spectrogram")
  }
}


object WavRun {
  /** null without `--wav` */
  def of(options: Seq[String]): WavRun | Null = {
    val at = options.indexOf("--wav")
    if (at < 0) return null

    require(at + 1 < options.size, "--wav has no file after it")
    val words = options.take(at) ++ options.drop(at + 2)
    new WavRun(Path.of(options(at + 1)), if (words.contains("headphones")) Ears.Headphones else Ears.Speakers, words.filter(_ != "headphones").to(ArraySeq))
  }
}
