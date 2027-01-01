package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}

/** Fields of a message of Protocol Buffers, one after another: `while (reader.next()) reader.field match { … }`. A field that is not read is passed over by the next `next`. */
private[osm] final class ProtobufReader(bytes: Array[Byte], private var at: Int, end: Int) {
  /** the number of the field we stand at */
  var field: Int = 0
  private var kind = 0
  private var isUnread = false

  def next(): Boolean = {
    if (isUnread) skip()
    if (at >= end) false else {
      val key = varint().toInt
      field = key >>> 3
      kind = key & 7
      isUnread = true
      true
    }
  }

  def int64(): Long = {
    isUnread = false
    varint()
  }

  def int32(): Int = int64().toInt

  /** zigzag */
  def sint64(): Long = ProtobufReader.signed(int64())

  def message(): ProtobufReader = {
    val size = length()
    at += size
    new ProtobufReader(bytes, at - size, at)
  }

  /** a packed field, by [[hasMore]] and [[varint]] */
  def packed(): ProtobufReader = message()

  def string(): String = {
    val size = length()
    at += size
    new String(bytes, at - size, size, java.nio.charset.StandardCharsets.UTF_8)
  }

  def content(): Array[Byte] = {
    val size = length()
    at += size
    java.util.Arrays.copyOfRange(bytes, at - size, at).nn
  }

  /** another one that begins where this stands */
  def again: ProtobufReader = new ProtobufReader(bytes, at, end)

  def hasMore: Boolean = at < end

  def varint(): Long = {
    var (value, shift) = (0L, 0)
    var byte = bytes(at)
    at += 1
    while (byte < 0) {
      value |= (byte & 0x7fL) << shift
      shift += 7
      byte = bytes(at)
      at += 1
    }
    value | byte.toLong << shift
  }

  def signedVarint(): Long = ProtobufReader.signed(varint())

  private def length(): Int = {
    isUnread = false
    val size = varint().toInt
    if (size < 0 || size > end - at) throw new OsmException(s"a field of $size bytes where ${end - at} are left: the file is broken")
    size
  }

  private def skip(): Unit = {
    isUnread = false
    kind match {
      case 0 => varint()
      case 1 => at += 8
      case 2 =>
        val size = length()
        at += size
      case 5 => at += 4
      case other => throw new OsmException(s"a field of the kind $other: this is no message of Protocol Buffers")
    }
  }
}


private[osm] object ProtobufReader {
  /** a field that is not there */
  def empty: ProtobufReader = new ProtobufReader(new Array(0), 0, 0)

  private def signed(value: Long): Long = (value >>> 1) ^ -(value & 1)
}
