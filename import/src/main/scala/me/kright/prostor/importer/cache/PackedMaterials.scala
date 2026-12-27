package me.kright.prostor.importer.cache

import me.kright.prostor.model.*

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, DataInputStream, DataOutputStream}
import scala.collection.immutable.ArraySeq

/** Materials whose images are numbers, to be read when the images are there. */
final class PackedMaterials(private val bytes: Array[Byte]) {
  def read(images: ArraySeq[TexelImage]): ArraySeq[Material] =
    PackedMaterials.codec(numberOf = _ => throw new IllegalStateException, imageOf = images(_)).read(new DataInputStream(new ByteArrayInputStream(bytes)))
}

object PackedMaterials {
  def apply(materials: ArraySeq[Material], numberOf: TexelImage => Int): PackedMaterials = {
    val out = new ByteArrayOutputStream
    codec(numberOf, imageOf = _ => throw new IllegalStateException).write(materials, new DataOutputStream(out))
    new PackedMaterials(out.toByteArray)
  }

  given PackedCodec[PackedMaterials] = PackedCodec[PackedMaterials](codec(_ => 0, _ => throw new IllegalStateException).layout) { (value, out) =>
    PackedCodec.bytes.write(value.bytes, out)
  }(in => new PackedMaterials(PackedCodec.bytes.read(in)))

  private def codec(numberOf: TexelImage => Int, imageOf: Int => TexelImage): PackedCodec[ArraySeq[Material]] = {
    given PackedCodec[Image] = PackedCodec[Image]("image") { (image, out) =>
      image match {
        case prepared: TexelImage => out.writeInt(numberOf(prepared))
        case source: SourceImage => throw new IllegalArgumentException(s"image '${source.name}' is not prepared")
      }
    }(in => imageOf(in.readInt()))
    val wraps = PackedCodec.derived[Wrap]
    val images = summon[PackedCodec[Image]]
    given texture: PackedCodec[Texture] = PackedCodec[Texture](s"Texture(${images.layout}, ${wraps.layout}, ${wraps.layout}, smooth)") { (texture, out) =>
      images.write(texture.image, out)
      wraps.write(texture.wrapU, out)
      wraps.write(texture.wrapV, out)
      out.writeBoolean(texture.smooth)
    }(in => new Texture(images.read(in), wraps.read(in), wraps.read(in), in.readBoolean()))
    given textures: PackedCodec[Texture | Null] = PackedCodec.orNull(texture)
    given PackedCodec[SlotMap] = PackedCodec.derived
    given slots: PackedCodec[MaterialSlot | Null] = PackedCodec.orNull(PackedCodec.derived[MaterialSlot])
    given PackedCodec[Material] = PackedCodec.derived[Material]
    summon[PackedCodec[ArraySeq[Material]]]
  }
}
