package me.kright.prostor.gltf

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.{ByteBuffer, ByteOrder}
import java.util.Base64
import scala.collection.mutable

/** Writes accessors into one buffer and joins them with JSON written by hand. */
final class GltfBuilder {
  val buffer = ByteArrayOutputStream()
  val views = mutable.ArrayBuffer.empty[String]
  val accessors = mutable.ArrayBuffer.empty[String]

  def view(bytes: Array[Byte], stride: Option[Int] = None): Int = {
    while (buffer.size % 4 != 0) buffer.write(0)
    views += s"""{"buffer":0,"byteOffset":${buffer.size},"byteLength":${bytes.length}${stride.fold("")(s => s""","byteStride":$s""")}}"""
    buffer.write(bytes)
    views.size - 1
  }

  /** @param values as they lie in the file: whole numbers for whole types */
  def accessor(kind: String, component: ComponentType, values: Array[Double], normalized: Boolean = false,
               stride: Option[Int] = None, offset: Int = 0, sparse: String = ""): Int = {
    val width = GltfBuilder.widths(kind)
    val index = view(GltfBuilder.packed(width, component, values, stride.getOrElse(width * component.size), offset), stride)
    declare(s""""bufferView":$index,"byteOffset":$offset,"componentType":${component.code},"normalized":$normalized,""" +
      s""""count":${values.length / width},"type":"$kind"$sparse""")
  }

  def declare(fields: String): Int = {
    accessors += s"{$fields}"
    accessors.size - 1
  }

  /** @param rest more fields of the file */
  def json(rest: String, uri: Option[String] = None): String = {
    val ownUri = uri.fold("")(text => s""","uri":"$text"""")
    val data = if (buffer.size == 0) "" else
      s""","buffers":[{"byteLength":${buffer.size}$ownUri}],"bufferViews":[${views.mkString(",")}],"accessors":[${accessors.mkString(",")}]"""
    s"""{"asset":{"version":"2.0"}$data${if (rest.isEmpty) "" else s",$rest"}}"""
  }

  def embedded(rest: String): Array[Byte] =
    json(rest, Some(s"data:application/octet-stream;base64,${Base64.getEncoder.encodeToString(buffer.toByteArray)}")).getBytes(UTF_8)

  def glb(rest: String): Array[Byte] =
    GltfBuilder.glb(json(rest), buffer.toByteArray)
}

object GltfBuilder {
  val widths = Map("SCALAR" -> 1, "VEC2" -> 2, "VEC3" -> 3, "VEC4" -> 4)

  /** what lies between the elements is 0x7F, which gives itself away when read */
  def packed(width: Int, component: ComponentType, values: Array[Double], stride: Int, offset: Int): Array[Byte] = {
    val count = values.length / width
    val result = ByteBuffer.wrap(Array.fill[Byte](offset + (count - 1) * stride + width * component.size)(0x7F)).order(ByteOrder.LITTLE_ENDIAN)
    for (i <- values.indices) {
      val at = offset + i / width * stride + i % width * component.size
      component match {
        case ComponentType.Byte | ComponentType.UnsignedByte => result.put(at, values(i).toInt.toByte)
        case ComponentType.Short | ComponentType.UnsignedShort => result.putShort(at, values(i).toInt.toShort)
        case ComponentType.UnsignedInt => result.putInt(at, values(i).toLong.toInt)
        case ComponentType.Float => result.putFloat(at, values(i).toFloat)
      }
    }
    result.array
  }

  def glb(json: String, binary: Array[Byte]): Array[Byte] = {
    val text = json.getBytes(UTF_8)
    val textSize = (text.length + 3) / 4 * 4
    val binarySize = (binary.length + 3) / 4 * 4
    val length = 12 + 8 + textSize + (if (binarySize > 0) 8 + binarySize else 0)
    val result = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)
    result.put("glTF".getBytes(UTF_8)).putInt(2).putInt(length).putInt(textSize).put("JSON".getBytes(UTF_8)).put(text)
    while (result.position() < 20 + textSize) result.put(' '.toByte)
    if (binarySize > 0) result.putInt(binarySize).put("BIN\u0000".getBytes(UTF_8)).put(binary)
    result.array
  }
}
