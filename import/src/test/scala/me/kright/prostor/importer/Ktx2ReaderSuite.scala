package me.kright.prostor.importer

import me.kright.prostor.importer.files.{Ktx2Reader, KtxTexture}
import me.kright.prostor.model.{TexelFormat, TexelImage}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.util.{Random, Using}

class Ktx2ReaderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  for ((format, srgb, width, height) <- Seq(
    (TexelFormat.Bc7, true, 64, 64), (TexelFormat.Bc7, false, 5, 7), (TexelFormat.Bc5, false, 30, 1),
    (TexelFormat.Bc1, true, 12, 9), (TexelFormat.Bc1, false, 8, 8), (TexelFormat.Bc2, true, 16, 4), (TexelFormat.Bc2, false, 4, 4),
    (TexelFormat.Bc3, true, 20, 20), (TexelFormat.Bc3, false, 7, 16), (TexelFormat.Rgba8, true, 17, 40), (TexelFormat.Rgba8, false, 1, 1))) {
    test(s"what libktx writes is read: $format, sRGB $srgb, $width × $height") {
      val image = TestImages.blocks(width, height, format, srgb)
      val read = Ktx2Reader.read("again", MemorySegment.ofArray(written(image)).nn)
      assert((read.name, read.width, read.height, read.format, read.srgb) == ("again", width, height, format, srgb))
      assert(read.levels.size == image.levels.size)
      assert(read.levels.zip(image.levels).forall(_.mismatch(_) == -1))
    }
  }

  test("a text is read back by its key, among others and from none") {
    val image = TestImages.blocks(16, 16, TexelFormat.Bc7, srgb = true)
    val file = Files.createTempFile("texts", ".ktx2").nn
    for (texts <- Vector(Map.empty, Map("one" -> "1"), Map("on" -> "", "one" -> "sphère", "other" -> "x" * 1001))) {
      KtxTexture.write(image, file, texts)
      val bytes = MemorySegment.ofArray(Files.readAllBytes(file)).nn
      for (key <- Vector("on", "one", "other", "none")) assert(Option(Ktx2Reader.text(bytes, key)) == texts.get(key), s"$key of ${texts.keys}")
    }
    Files.delete(file)
  }

  test("20 000 spoilt files give an image or a refusal, and none takes more memory than its file") {
    val random = Random(42)
    val files = Seq(TestImages.blocks(64, 64, TexelFormat.Bc7, srgb = true), TestImages.blocks(5, 7, TexelFormat.Rgba8, srgb = false)).map(written)
    val outcomes = for (i <- 0 until 20_000) yield {
      val file = files(i % files.size)
      val spoilt = if (random.nextInt(4) == 0) file.take(random.nextInt(file.length)) else file.clone
      for (_ <- 0 to random.nextInt(4) if spoilt.nonEmpty) {
        val reach = if (random.nextBoolean()) 80 else 300
        spoilt(random.nextInt(Math.min(spoilt.length, reach))) = Seq(random.nextInt(), 0, 255, 1)(random.nextInt(4)).toByte
      }
      try {
        val image = Ktx2Reader.read(s"spoilt $i", MemorySegment.ofArray(spoilt).nn)
        Ktx2Reader.text(MemorySegment.ofArray(spoilt).nn, "absent")
        assert(image.levels.map(_.byteSize).sum <= spoilt.length)
        "read"
      } catch {
        case _: IllegalArgumentException => "refused"
      }
    }
    val counts = outcomes.groupBy(identity).map((outcome, all) => s"${all.size} $outcome")
    info(counts.mkString(", "))
    assert(outcomes.toSet == Set("read", "refused"))
  }

  test("each lie of a header is refused by its name") {
    val file = written(TestImages.blocks(16, 16, TexelFormat.Bc7, srgb = true))
    val level0 = 80
    for ((problem, spoil) <- Seq[(String, ByteBuffer => Any)](
      ("no header", _.put(0, 0.toByte)),
      ("format 9", _.putInt(12, 9)),
      ("it is 16 × -1", _.putInt(24, -1)),
      ("it is 1000000 × 16", _.putInt(20, 1_000_000)),
      ("depth is 2", _.putInt(28, 2)),
      ("layers is 1", _.putInt(32, 1)),
      ("faces is 6", _.putInt(36, 6)),
      ("supercompression is 2", _.putInt(44, 2)),
      ("6 levels", _.putInt(40, 6)),
      ("0 levels", _.putInt(40, 0)),
      ("level 0 has 1024 bytes, not 256", _.putLong(level0 + 8, 1024)),
      ("level 0 lies at -8", _.putLong(level0, -8)),
      ("level 0 lies at 9223372036854775807", _.putLong(level0, Long.MaxValue)),
      ("level 0 lies at 0", _.putLong(level0, 0)))) {
      val spoilt = file.clone
      spoil(ByteBuffer.wrap(spoilt).nn.order(LITTLE_ENDIAN).nn)
      val error = intercept[IllegalArgumentException](Ktx2Reader.read("wall", MemorySegment.ofArray(spoilt).nn))
      assert(error.getMessage.nn.startsWith("image 'wall' is not a KTX2 file that is read here: ") && error.getMessage.nn.contains(problem))
    }
  }

  test("a level that is said to lie before its record, or beyond all numbers, is refused before the file is read so far") {
    val file = written(TestImages.blocks(16, 16, TexelFormat.Bc7, srgb = true))
    val level1 = 80 + 24
    def bytesTo(offset: Long, length: Long): Long =
      Ktx2Reader.bytesTo(first = 1, MemorySegment.ofArray(ByteBuffer.wrap(file.clone).order(LITTLE_ENDIAN).putLong(level1, offset).putLong(level1 + 8, length).array))
    assert(bytesTo(offset = 300, length = 64) == 364)
    for ((offset, length) <- Seq((0L, 0L), (10L, 20L), (-1L, 64L), (300L, -300L), (300L, Long.MaxValue), (Long.MaxValue, 64L), (Long.MinValue, Long.MinValue))) {
      assert(intercept[IllegalArgumentException](bytesTo(offset, length)).getMessage.nn.contains(s"level 1 has $length bytes at $offset"))
    }
  }

  test("no code of the import lets libktx or stb open a file") {
    val sources = Using.resource(Files.walk(Path.of("src/main")).nn)(_.toScala(Vector)).filter(_.toString.endsWith(".scala"))
    val opening = """(CreateFrom|OpenFrom|STBImage\b|stbi_)""".r
    assert(sources.nonEmpty)
    assert(sources.filter(source => opening.findFirstIn(Files.readString(source).nn).nonEmpty).isEmpty)
  }

  private def written(image: TexelImage): Array[Byte] = {
    val folder = Files.createTempDirectory("prostor-ктх").nn
    val file = folder.resolve("image.ktx2").nn
    try {
      KtxTexture.write(image, file)
      Files.readAllBytes(file).nn
    } finally {
      Files.deleteIfExists(file)
      Files.delete(folder)
    }
  }
}
