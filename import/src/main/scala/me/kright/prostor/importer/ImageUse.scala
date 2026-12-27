package me.kright.prostor.importer

import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.{EncodedImage, SourceImage, TexelFormat, TexelImage}

import scala.collection.immutable.ArraySeq

/** What a material makes of its images. Equal uses are one prepared image; all that changes its texels is here, so the cache can name it. */
enum ImageUse derives CanEqual {
  /** made already, only copied */
  case Ready(image: TexelImage)
  /** a [[TexelFile]]: neither unpacked nor packed again
   *
   * @param isCutOut its chain ends where that of [[CutOut]] does */
  case ReadyFile(image: EncodedImage, isColor: Boolean, isCutOut: Boolean)
  case Colors(image: SourceImage, opaque: Boolean)
  case CutOut(image: SourceImage, threshold: Double)
  case Numbers(image: SourceImage)
  case Normals(image: SourceImage, scale: Double)
  /** of the maps that are there, see [[SurfaceMips]] */
  case Surface(surface: SourceImage | Null, roughness: Double, occlusion: SourceImage | Null, occlusionStrength: Double,
               normals: ImageUse.Normals | Null)

  def name: String = this match {
    case Ready(image) => image.name
    case _ => givingSize(0).name
  }

  /** the images whose largest sides are those of the result; none if it is ready */
  def givingSize: ArraySeq[SourceImage] = this match {
    case Ready(_) => ArraySeq.empty
    case ReadyFile(image, _, _) => ArraySeq(image)
    case Colors(image, _) => ArraySeq(image)
    case CutOut(image, _) => ArraySeq(image)
    case Numbers(image) => ArraySeq(image)
    case Normals(image, _) => ArraySeq(image)
    case Surface(surface, _, occlusion, _, normals) =>
      val maps = ArraySeq(surface, occlusion).collect { case map: SourceImage => map }
      if (maps.nonEmpty) maps else ArraySeq(normals.nn.image)
  }

  def srgb: Boolean = this match {
    case Ready(image) => image.srgb
    case ReadyFile(_, isColor, _) => isColor
    case Colors(_, _) | CutOut(_, _) => true
    case _ => false
  }

  def format(compress: Boolean): TexelFormat = this match {
    case Ready(image) => image.format
    case _ if !compress => TexelFormat.Rgba8
    case Normals(_, _) => TexelFormat.Bc5
    case _ => TexelFormat.Bc7
  }

  def levelCount(width: Int, height: Int): Int = this match {
    case Ready(image) => image.levels.size
    case CutOut(_, _) => CutOutCoverage.levelCount(width, height)
    case _ => MipChain.levelCount(width, height)
  }
}

object ImageUse {
  given CanEqual[ImageUse | Null, Null] = CanEqual.derived
}
