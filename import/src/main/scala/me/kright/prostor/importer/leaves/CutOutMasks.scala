package me.kright.prostor.importer.leaves

import me.kright.prostor.importer.{Pixels, given}
import me.kright.prostor.importer.files.{BlockUnpacker, ImageDecoder}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.util.concurrent.ConcurrentHashMap
import scala.util.Using

/** Decodes an image once for all meshes that ask how much of them it leaves. */
final class CutOutMasks {
  private val masks = ConcurrentHashMap[(Image, Double), CutOutMask]()

  /** by the alpha of the base colour; of a blended material what is more there than not */
  def shareOf(material: Material, shown: ShownTriangles): Double = {
    val threshold = material.state match {
      case MaterialState.Opaque => 0.0
      case MaterialState.CutOut(least) => least / Math.max(material.opacity, 1e-3)
      case MaterialState.Blended | MaterialState.Marking(_) => 0.5
    }
    val map = material.baseColorMap
    if (map == null || threshold <= 0.0) 1.0 else {
      val mask = maskOf(map.image, threshold)
      if (mask != null) mask.shareOf(shown, map, material.uv) else CutOutMasks.shareUnknown
    }
  }

  private def maskOf(image: Image, threshold: Double): CutOutMask | Null =
    try {
      masks.computeIfAbsent((image, threshold), _ => Using.resource(Arena.ofConfined()) { decoded =>
        CutOutMask(texelsOf(image)(using decoded), threshold)
      })
    } catch {
      // blocks of BC7; or the job of the image refuses it and says where it is; one that comes out of the cache is not missed
      case _: IllegalArgumentException => null
    }

  private def texelsOf(image: Image)(using Arena): Pixels = image match {
    case source: SourceImage => ImageDecoder.decode(source)
    case prepared: TexelImage => BlockUnpacker.unpack(prepared.levels(0), prepared.format, prepared.width, prepared.height)
  }
}

object CutOutMasks {
  // where the texels are not read
  private inline val shareUnknown = 0.5
}
