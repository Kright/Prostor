package me.kright.prostor.bench

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.vulkan.*

import java.io.{ByteArrayOutputStream, DataInputStream, DataOutputStream}
import java.lang.foreign.ValueLayout
import java.nio.file.{Files, Path}
import java.security.MessageDigest
import java.util.HexFormat
import scala.util.Using

/** What a frame has left: the light, before the tone, and what the window shows. */
final class BenchPicture(val light: BenchImage, val shown: BenchImage) {
  /** a header and the texels of both */
  private def bytes: Array[Byte] = {
    val into = new ByteArrayOutputStream(light.bytes.length + shown.bytes.length + 64)
    val data = new DataOutputStream(into)
    for (image <- Seq(light, shown)) {
      data.writeInt(image.width)
      data.writeInt(image.height)
      data.writeUTF(image.format.toString)
      data.write(image.bytes)
    }
    into.toByteArray
  }

  /** equal for pictures that are equal bit for bit, and for no others */
  lazy val hash: String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes))

  def write(file: Path): Unit = Files.write(file, bytes)
}


object BenchPicture {
  /** of the last frame, between two of them */
  def of(app: ProstorApp): BenchPicture = {
    import app.given
    new BenchPicture(read(app.picture.resolved.whole), read(app.canvas.shown(0).whole))
  }

  def read(file: Path): BenchPicture = Using.resource(new DataInputStream(Files.newInputStream(file))) { data =>
    def image(): BenchImage = {
      val (width, height) = (data.readInt(), data.readInt())
      val format = VulkanFormat.valueOf(data.readUTF())
      new BenchImage(width, height, format, data.readNBytes(format.byteSize(width, height).toInt))
    }

    new BenchPicture(light = image(), shown = image())
  }

  private def read(view: VulkanImageView)(using device: VulkanDevice): BenchImage = {
    Using.resource(new VulkanReadback(s"bench/${view.image.label}", view.bytes)) { readback =>
      device.queue.run("bench/read")(_.read(view, readback))
      new BenchImage(view.width, view.height, view.format, readback.await().toArray(ValueLayout.JAVA_BYTE))
    }
  }
}
