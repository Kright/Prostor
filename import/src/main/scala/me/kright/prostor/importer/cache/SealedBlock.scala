package me.kright.prostor.importer.cache

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, DataInputStream, DataOutputStream, InputStream, OutputStream}
import java.nio.charset.StandardCharsets.{US_ASCII, UTF_8}
import java.security.MessageDigest

/** A value at the beginning of a file, with its length and a checksum. What is spoilt, cut or of another layout is refused before it is taken apart.
 *
 * @param signature the first 8 bytes of the file
 * @param version   to be raised when equal bytes mean something else; a change of the fields is seen without it */
final class SealedBlock[T](signature: String, version: Int)(using codec: PackedCodec[T]) {
  private val start: Array[Byte] = signature.getBytes(US_ASCII)
  require(start.length == 8, s"the signature '$signature' has ${start.length} bytes, not 8")

  /** of the version and the layout */
  val print: Array[Byte] = MessageDigest.getInstance("SHA-256").digest(s"$version ${codec.layout}".getBytes(UTF_8)).take(8)

  /** @return how many bytes it takes */
  def write(value: T, out: OutputStream): Int = {
    val body = new ByteArrayOutputStream
    codec.write(value, new DataOutputStream(body))
    val data = new DataOutputStream(out)
    data.write(start)
    data.write(print)
    data.writeInt(body.size)
    data.writeInt(Checksum.of(body.toByteArray))
    body.writeTo(data)
    data.flush()
    SealedBlock.headerBytes + body.size
  }

  /** @return null if it is not of this version and layout */
  def read(in: InputStream): (value: T, bytes: Int) | Null = {
    val data = new DataInputStream(in)
    require(data.readNBytes(8).sameElements(start), s"it does not begin with '$signature'")
    if (data.readNBytes(8).sameElements(print)) {
      val length = data.readInt()
      val expected = data.readInt()
      require(length >= 0, s"a block of $length bytes")
      val body = data.readNBytes(length)
      require(body.length == length && Checksum.of(body) == expected, s"a block of $length bytes is cut short or spoilt")
      val rest = new DataInputStream(new ByteArrayInputStream(body))
      val value = codec.read(rest)
      require(rest.available == 0, s"${rest.available} bytes too many in a block of $length")
      (value = value, bytes = SealedBlock.headerBytes + length)
    } else null
  }
}


private[importer] object SealedBlock {
  inline val headerBytes = 24
}
