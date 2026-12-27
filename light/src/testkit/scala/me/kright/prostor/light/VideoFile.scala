package me.kright.prostor.light

import java.io.BufferedOutputStream
import java.nio.file.Path

/** 60 frames a second of RGBA, through `ffmpeg`
 *
 * @param coding its options */
final class VideoFile(file: Path, width: Int, height: Int, coding: String*) extends AutoCloseable {
  private val process = new ProcessBuilder((Seq("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", s"${width}x$height", "-r", "60", "-i", "-") ++
    coding :+ file.toString)*).inheritIO().redirectInput(ProcessBuilder.Redirect.PIPE).start()
  private val out = new BufferedOutputStream(process.getOutputStream, 1 << 20)

  def add(pixels: Array[Byte]): Unit = out.write(pixels)

  override def close(): Unit = {
    out.close()
    process.waitFor()
  }
}


object VideoFile {
  val lossless: Seq[String] = Seq("-c:v", "libx264rgb", "-preset", "ultrafast", "-threads", "4", "-qp", "0")
  /** for any player */
  val small: Seq[String] = Seq("-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "18", "-threads", "4")
}
