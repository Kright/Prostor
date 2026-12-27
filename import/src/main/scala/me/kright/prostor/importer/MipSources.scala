package me.kright.prostor.importer

import me.kright.prostor.importer.files.ImageDecoder
import me.kright.prostor.model.SourceImage

import java.lang.foreign.Arena

/** Decodes the images of a use and says what their texels mean. */
private object MipSources {
  /** @param spread of the normals, for a surface map that is widened by them */
  def of(use: ImageUse, spread: NormalVariance | Null)(using Arena): MipSource =
    use match {
      case ImageUse.Ready(_) | ImageUse.ReadyFile(_, _, _) => throw IllegalStateException(s"image '${use.name}' needs no mips")
      case ImageUse.Colors(image, opaque) => ColorMips(ImageDecoder.decode(image), opaque)
      case ImageUse.CutOut(image, _) => ColorMips(ImageDecoder.decode(image), opaque = false)
      case ImageUse.Numbers(image) => DataMips(ImageDecoder.decode(image))
      case ImageUse.Normals(image, scale) => NormalMips(ImageDecoder.decode(image), scale)
      case ImageUse.Surface(surface, roughness, occlusion, occlusionStrength, _) =>
        val surfaceTexels = decoded(surface)
        val occlusionTexels = if (occlusion eq surface) surfaceTexels else decoded(occlusion)
        SurfaceMips(surfaceTexels, roughness, occlusionTexels, occlusionStrength, spread)
    }

  private def decoded(image: SourceImage | Null)(using Arena): Pixels | Null =
    if (image == null) null else ImageDecoder.decode(image)
}
