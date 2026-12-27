package me.kright.prostor.importer

import com.sun.management.ThreadMXBean
import me.kright.prostor.importer.files.ImageDecoder
import me.kright.prostor.model.EncodedImage
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.lang.management.ManagementFactory
import scala.util.Random

class ImageDecoderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  // the corners at the top, the middle and the second texel from below left, as 0xRRGGBBAA; printed by src/testkit/resources/make.py
  private val byPillowAndOpenCv = Seq(
    "gray-alpha16.png" -> Seq(0xa5a5a54d, 0xd5d5d524, 0xbebebe32, 0x545454ae),
    "gray-alpha8.png" -> Seq(0x292929f8, 0x656565d3, 0x0e0e0eb9, 0xbfbfbfc1),
    "gray.jpg" -> Seq(0x282828ff, 0xebebebff, 0x8c8c8cff, 0x2d2d2dff),
    "gray1.png" -> Seq(0x000000ff, 0xffffffff, 0xffffffff, 0x000000ff),
    "gray16.png" -> Seq(0x828282ff, 0x505050ff, 0x8f8f8fff, 0x6e6e6eff),
    "gray2.png" -> Seq(0x555555ff, 0xffffffff, 0x000000ff, 0x555555ff),
    "gray4.png" -> Seq(0x777777ff, 0x222222ff, 0x888888ff, 0xccccccff),
    "gray8-gamma.png" -> Seq(0x444444ff, 0xf1f1f1ff, 0x757575ff, 0xe0e0e0ff),
    "gray8.png" -> Seq(0x444444ff, 0xf1f1f1ff, 0x757575ff, 0xe0e0e0ff),
    "palette4-alpha.png" -> Seq(0x3a5e48a0, 0xe3559464, 0x9f62ac28, 0x28f762c8),
    "palette8.png" -> Seq(0x6711ebff, 0xe6e282ff, 0xaa6b34ff, 0xa967b3ff),
    "rgb16.png" -> Seq(0xecbe88ff, 0x1a3944ff, 0x042b44ff, 0xa800ddff),
    "rgb8-key.png" -> Seq(0x367e8a00, 0x4c528cff, 0x3c0e52ff, 0xb69a60ff),
    "rgb8-profile.png" -> Seq(0x6a0512ff, 0x7569b5ff, 0xef97cdff, 0xff161fff),
    "rgb8.png" -> Seq(0x74bdc0ff, 0xce2df8ff, 0x455131ff, 0xc2af57ff),
    "rgba16.png" -> Seq(0xe7ede661, 0xa6e16477, 0x7e34061f, 0x4f9f747f),
    "rgba8.png" -> Seq(0x10dbf707, 0x599bb944, 0xe47d8c49, 0x01e02119),
    "ycbcr-420.jpg" -> Seq(0x2cd93fff, 0xebdcb3ff, 0x8d8793ff, 0x2a3d67ff),
    "ycbcr-444.jpg" -> Seq(0x28dc3dff, 0xebdcb1ff, 0x8b888fff, 0x2b3b6cff),
    "ycbcr-profile.jpg" -> Seq(0x28dc3dff, 0xebdcb1ff, 0x8b888fff, 0x2b3b6cff),
    "ycbcr-progressive.jpg" -> Seq(0x2cd93fff, 0xebdcb3ff, 0x8d8793ff, 0x2a3d67ff)
  )

  for ((name, expected) <- byPillowAndOpenCv) {
    test(s"$name is read as other decoders read it") {
      val pixels = ImageDecoder.decode(TestImages.encoded(s"images/$name"))
      val places = Seq((0, 0), (pixels.width - 1, 0), (pixels.width / 2, pixels.height / 2), (1, pixels.height - 1))
      val roundingsOfJpeg = if (name.endsWith(".jpg")) 3 else 0
      for (((x, y), texel) <- places.zip(expected)) {
        val channels = TestImages.channels(pixels(x, y)).zip(TestImages.channels(Integer.reverseBytes(texel)))
        assert(channels.forall((a, e) => Math.abs(a - e) <= roundingsOfJpeg), s"at $x, $y: ${pixels(x, y).toHexString}")
      }
    }
  }

  private val startOfScan = Array(0xFF, 0xDA).map(_.toByte)

  test("the size comes from the header") {
    assert(ImageDecoder.size(TestImages.encoded("images/rgb8.png")).toTuple == (7, 5))
    assert(ImageDecoder.size(TestImages.encoded("images/ycbcr-420.jpg")).toTuple == (40, 24))
  }

  test("a header that promises too much is refused before memory is taken") {
    for ((width, height, problem) <- Seq((20000, 4, "the limit is 16384"), (4, 20000, "the limit is 16384"), (16384, 16384, "do not fit into"))) {
      val image = EncodedImage("huge", TestImages.withSize(TestImages.bytes("images/rgba8.png"), width, height))
      val threads = ManagementFactory.getThreadMXBean.asInstanceOf[ThreadMXBean]
      val before = threads.getCurrentThreadAllocatedBytes
      val error = intercept[IllegalArgumentException](ImageDecoder.decode(image))
      val allocated = threads.getCurrentThreadAllocatedBytes - before
      assert(error.getMessage.nn.contains(problem))
      assert(allocated < 1_000_000)
    }
  }

  test("a JPEG of many scans, each a pass over the whole image, is refused; what looks like them in metadata is not") {
    val jpeg = TestImages.bytes("images/ycbcr-progressive.jpg")
    val lastScan = jpeg.drop(jpeg.lastIndexOfSlice(startOfScan)).dropRight(2)
    def withScans(count: Int): Array[Byte] = jpeg.dropRight(2) ++ Array.fill(count)(lastScan).flatten ++ jpeg.takeRight(2)
    val comment = Array(0xFF, 0xFE, 0x40, 0x02).map(_.toByte) ++ Array.fill(0x2000)(startOfScan).flatten

    ImageDecoder.decode(EncodedImage("patient", withScans(80)))
    ImageDecoder.decode(EncodedImage("commented", jpeg.take(2) ++ comment ++ jpeg.drop(2)))
    val error = intercept[IllegalArgumentException](ImageDecoder.size(EncodedImage("endless", withScans(5000))))
    assert(error.getMessage.nn.contains("scans, the limit is 100"))
  }

  test("what is no PNG or JPEG, and what is printed in CMYK, is refused by the name of the image") {
    for (image <- Seq(EncodedImage("text", "GIF89a".getBytes.nn), EncodedImage("empty", new Array[Byte](0)), TestImages.encoded("images/cmyk.jpg"))) {
      val error = intercept[IllegalArgumentException](ImageDecoder.decode(image))
      assert(error.getMessage.nn.startsWith(s"image '${image.name}' cannot be read"))
    }
  }

  test("spoilt files give an image or a refusal") {
    val random = Random(42)
    val names = Seq("rgb8.png", "palette4-alpha.png", "rgba16.png", "ycbcr-420.jpg", "ycbcr-progressive.jpg", "gray.jpg")
    val outcomes = for (i <- 0 until 3000) yield {
      val bytes = TestImages.bytes(s"images/${names(i % names.size)}")
      val spoilt = if (random.nextInt(4) == 0) bytes.take(random.nextInt(bytes.length)) else bytes
      for (_ <- 0 to random.nextInt(4) if spoilt.nonEmpty) spoilt(random.nextInt(spoilt.length)) = random.nextInt().toByte
      try {
        ImageDecoder.decode(EncodedImage(s"spoilt $i", spoilt))
        "read"
      } catch {
        case _: IllegalArgumentException => "refused"
      }
    }
    assert(outcomes.toSet == Set("read", "refused"))
  }
}
