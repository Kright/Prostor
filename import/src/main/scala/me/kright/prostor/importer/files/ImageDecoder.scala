package me.kright.prostor.importer.files

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.cache.MemoryInputStream
import me.kright.prostor.importer.Pixels
import me.kright.prostor.model.{EncodedImage, RawImage, SourceImage, StreamMemory}

import java.awt.image.{ColorModel, DataBuffer, IndexColorModel, Raster}
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.{ImageIO, ImageReader}
import scala.util.control.NonFatal

/** PNG and JPEG into the numbers of the file: profiles, gamma and orientation are ignored, as glTF asks. A `RawImage` is such numbers already, of a
 * [[TexelFile]] the first level is taken. */
object ImageDecoder {
  val maxSide = 16384

  // deflate shrinks at most 1032 times, a texel of PNG takes a bit or more, a block of JPEG a bit for its 64 texels
  private val maxTexelsInByte = 1032 * 8L

  // encoders write some ten; each goes over the whole image, be it a few bytes long
  private val maxScans = 100

  /** By the header alone. */
  def size(image: SourceImage): (width: Int, height: Int) = image match {
    case raw: RawImage =>
      requireSides(raw.width, raw.height)
      (raw.width, raw.height)
    case encoded: EncodedImage if TexelFile.isOne(encoded.bytes) =>
      val file = TexelFile.open(encoded.name, encoded.bytes)
      (file.width, file.height)
    case encoded: EncodedImage => reading(encoded)(checkedSize(encoded, _))
  }

  /** in the given arena, or in the memory of a `RawImage` */
  def decode(image: SourceImage)(using Arena): Pixels = image match {
    case raw: RawImage => Pixels(raw.width, raw.height, raw.texels)
    case encoded: EncodedImage if TexelFile.isOne(encoded.bytes) => TexelFile.open(encoded.name, encoded.bytes).level(0)
    case encoded: EncodedImage => reading(encoded) { reader =>
      checkedSize(encoded, reader)
      val decoded = reader.read(0).nn
      unpack(decoded.getRaster.nn, decoded.getColorModel.nn)
    }
  }

  private def reading[T](image: EncodedImage)(action: ImageReader => T): T =
    try {
      val reader = ImageIO.getImageReadersByFormatName(format(image.bytes)).nn.next.nn
      try {
        reader.setInput(MemoryCacheImageInputStream(MemoryInputStream(image.bytes)), true, true)
        action(reader)
      } finally {
        reader.dispose()
      }
    } catch {
      case NonFatal(problem) =>
        throw IllegalArgumentException(s"image '${image.name}' cannot be read: ${problem.getMessage}", problem)
    }

  private def format(bytes: MemorySegment): String =
    if (StreamMemory.startsWith(bytes, Array(0x89, 'P', 'N', 'G').map(_.toByte))) {
      "png"
    } else if (StreamMemory.startsWith(bytes, Array(0xFF, 0xD8).map(_.toByte))) {
      "jpeg"
    } else {
      throw IllegalArgumentException("it is neither PNG, JPEG, DDS nor KTX2")
    }

  private def requireSides(width: Int, height: Int): Unit =
    require(width <= maxSide && height <= maxSide, s"it is $width × $height, the limit is $maxSide")

  private def checkedSize(image: EncodedImage, reader: ImageReader): (width: Int, height: Int) = {
    val width = reader.getWidth(0)
    val height = reader.getHeight(0)
    requireSides(width, height)
    require(width.toLong * height <= image.bytes.byteSize * maxTexelsInByte,
      s"$width × $height texels do not fit into ${image.bytes.byteSize} bytes")
    val scans = if (format(image.bytes) == "jpeg") countScans(image.bytes) else 0
    require(scans <= maxScans, s"it is drawn in $scans scans, the limit is $maxScans")
    (width, height)
  }

  /** from marker to marker, so that metadata do not count */
  private def countScans(jpeg: MemorySegment): Int = {
    def byte(i: Int): Int = jpeg.get(JAVA_BYTE, i) & 0xFF

    var scans = 0
    var i = 2
    while (i + 3 < jpeg.byteSize && !(byte(i) == 0xFF && byte(i + 1) == 0xD9)) {
      val hasLength = byte(i) == 0xFF && byte(i + 1) >= 0xC0 && byte(i + 1) < 0xFF && !(byte(i + 1) >= 0xD0 && byte(i + 1) <= 0xD8)
      if (hasLength) {
        if (byte(i + 1) == 0xDA) scans += 1
        i += 2 + (byte(i + 2) << 8 | byte(i + 3))
      } else {
        i += 1
      }
    }
    scans
  }

  private def unpack(raster: Raster, colors: ColorModel)(using Arena): Pixels = {
    require(colors.getNumColorComponents <= 3, "it is in CMYK, for print")

    val pixels = Pixels.allocate(raster.getWidth, raster.getHeight)
    val samples = new Array[Int](pixels.width * raster.getNumBands)
    val row = new Array[Int](pixels.width)
    val palette = colors match {
      case indexed: IndexColorModel => Array.tabulate(indexed.getMapSize)(i => packedArgb(indexed.getRGB(i)))
      case _ => Array.empty[Int]
    }
    for (y <- FastRange(pixels.height)) {
      readSamples(raster, y, samples)
      if (palette.nonEmpty) {
        for (x <- FastRange(row.length)) row(x) = palette(samples(x))
      } else {
        pack(samples, raster.getNumBands, row)
      }
      pixels.writeRow(y, row)
    }
    pixels
  }

  private def readSamples(raster: Raster, y: Int, samples: Array[Int]): Unit = {
    val left = raster.getMinX
    val row = raster.getMinY + y
    raster.getTransferType match {
      case DataBuffer.TYPE_BYTE =>
        val bytes = raster.getDataElements(left, row, raster.getWidth, 1, null).asInstanceOf[Array[Byte]]
        for (i <- FastRange(samples.length)) samples(i) = bytes(i) & 0xFF
      case DataBuffer.TYPE_USHORT =>
        val shorts = raster.getDataElements(left, row, raster.getWidth, 1, null).asInstanceOf[Array[Short]]
        for (i <- FastRange(samples.length)) samples(i) = ((shorts(i) & 0xFFFF) + 128) / 257
      case other =>
        throw IllegalArgumentException(s"samples of type $other are not known")
    }
  }

  private def pack(samples: Array[Int], bands: Int, row: Array[Int]): Unit =
    bands match {
      case 1 => for (x <- FastRange(row.length)) row(x) = gray(samples(x), alpha = 255)
      case 2 => for (x <- FastRange(row.length)) row(x) = gray(samples(2 * x), alpha = samples(2 * x + 1))
      case 3 => for (x <- FastRange(row.length)) row(x) = Pixels.pack(samples(3 * x), samples(3 * x + 1), samples(3 * x + 2), 255)
      case 4 => for (x <- FastRange(row.length)) row(x) = Pixels.pack(samples(4 * x), samples(4 * x + 1), samples(4 * x + 2), samples(4 * x + 3))
      case other => throw IllegalArgumentException(s"$other channels are not known")
    }

  private inline def gray(value: Int, alpha: Int): Int = Pixels.pack(value, value, value, alpha)

  private def packedArgb(argb: Int): Int =
    Pixels.pack(argb >>> 16 & 0xFF, argb >>> 8 & 0xFF, argb & 0xFF, argb >>> 24)
}
