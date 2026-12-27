package me.kright.prostor.importer

import me.kright.prostor.importer.files.{BlockUnpacker, TexelFile}
import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq

/** What each map of a material becomes, and which of its numbers go into the texels. */
private final class MaterialMaps(val material: Material) {
  import material.{baseColorMap, emissionMap, normalMap, occlusionMap, surfaceMap}

  private val state: MaterialState = material.state match {
    case MaterialState.CutOut(threshold) if threshold <= material.opacity =>
      MaterialState.CutOut(Math.min(threshold, MaterialMaps.leastFullAlpha * material.opacity))
    case other => other
  }
  private val slotMaps: Map[String, SlotMap] = if (material.slot != null) material.slot.maps else Map.empty

  private val baseColor: ImageUse | Null = use(baseColorMap, MapRole.Color)(useOfBaseColor)
  private val normals: ImageUse | Null = use(normalMap, MapRole.Normal)(ImageUse.Normals(_, material.normalScale))
  private val surface: ImageUse | Null = if (surfaceMap != null) use(surfaceMap, MapRole.Data)(madeSurface(_)) else madeSurface(null)
  private val emission: ImageUse | Null = use(emissionMap, MapRole.Color)(ImageUse.Colors(_, opaque = true))
  private val slot: Map[String, ImageUse] = slotMaps.map((name, map) => name -> use(map.texture, map.role)(useOf(map.role, _)).nn)

  val uses: ArraySeq[ImageUse] =
    ArraySeq(baseColor, normals, surface, emission).collect { case use: ImageUse => use } ++ slot.values

  def wantTangents: Boolean =
    normalMap != null || slotMaps.values.exists(_.role == MapRole.Normal)

  /** @return the material with prepared images; a number that has gone into the texels is 1 */
  def filled(images: ImageUse => TexelImage): Material = {
    def texture(source: Texture | Null, use: ImageUse | Null): Texture | Null =
      if (source == null || use == null) null else Texture(images(use), source.wrapU, source.wrapV, source.smooth)

    material.copy(
      state = state,
      roughness = if (roughnessIsInTexels) 1 else material.roughness,
      baseColorMap = texture(baseColorMap, baseColor),
      normalMap = texture(normalMap, normals),
      normalScale = if (normals.isInstanceOf[ImageUse.Normals]) 1 else material.normalScale,
      surfaceMap = texture(ArraySeq(surfaceMap, occlusionMap, normalMap).find(_ != null).orNull, surface),
      occlusionMap = null,
      occlusionStrength = 1,
      emissionMap = texture(emissionMap, emission),
      slot = if (material.slot == null) null else material.slot.copy(
        maps = slotMaps.map((name, map) => name -> map.copy(texture = texture(map.texture, slot(name)).nn))))
  }

  /** what is lost on the way */
  def notes: ArraySeq[String] = {
    val result = ArraySeq.newBuilder[String]
    if (occlusionMap != null) {
      if (!occlusionIsInTexels) {
        result += "occlusion left out, for it or the surface map is prepared already"
      } else if (surfaceMap != null && sampling(surfaceMap) != sampling(occlusionMap)) {
        result += "occlusion wraps and is smoothed as the surface map"
      }
    }
    if (normals != null && !normals.isInstanceOf[ImageUse.Normals] && surface.isInstanceOf[ImageUse.Surface]) {
      result += "roughness is not widened by the normal map, for that is prepared already"
    }
    result.result().map(note => s"material '${material.name}': $note")
  }

  private def sampling(texture: Texture): (Wrap, Wrap, Boolean) = (texture.wrapU, texture.wrapV, texture.smooth)

  private def roughnessIsInTexels: Boolean = surface match {
    case made: ImageUse.Surface => made.normals != null
    case _ => false
  }

  private def occlusionIsInTexels: Boolean = surface match {
    case made: ImageUse.Surface => made.occlusion != null
    case _ => false
  }

  private def use(texture: Texture | Null, role: MapRole)(ofSource: SourceImage => ImageUse | Null): ImageUse | Null =
    if (texture == null) null else texture.image match {
      case ready: TexelImage => ImageUse.Ready(ready)
      case file: EncodedImage if MaterialMaps.isReady(file) =>
        ImageUse.ReadyFile(file, isColor = role == MapRole.Color, isCutOut = (texture eq baseColorMap) && state.isInstanceOf[MaterialState.CutOut])
      case source: SourceImage => ofSource(source)
    }

  private def useOfBaseColor(image: SourceImage): ImageUse =
    state match {
      // the alpha that is compared has the opacity in it
      case MaterialState.CutOut(threshold) if material.opacity > 0 => ImageUse.CutOut(image, threshold / material.opacity)
      // the shader of a program may read the alpha of a solid thing too
      case other => ImageUse.Colors(image, opaque = other == MaterialState.Opaque && material.slot == null)
    }

  private def useOf(role: MapRole, image: SourceImage): ImageUse =
    role match {
      case MapRole.Color => ImageUse.Colors(image, opaque = false)
      case MapRole.Normal => ImageUse.Normals(image, scale = 1)
      case MapRole.Data => ImageUse.Numbers(image)
    }

  /** Without a normal map the factor of roughness stays in the material, so materials that differ in it alone share the image. */
  private def madeSurface(image: SourceImage | Null): ImageUse | Null = {
    val occlusion = if (occlusionMap == null) null else occlusionMap.image match {
      case file: EncodedImage if MaterialMaps.isReady(file) => null
      case source: SourceImage => source
      case _: TexelImage => null
    }
    val widening = normals match {
      case made: ImageUse.Normals => made
      case _ => null
    }
    if (image == null && occlusion == null && widening == null) {
      null
    } else {
      ImageUse.Surface(
        surface = image,
        roughness = if (widening != null) material.roughness else 1,
        occlusion = occlusion,
        occlusionStrength = if (occlusion != null) material.occlusionStrength else 1,
        normals = widening)
    }
  }
}

private object MaterialMaps {
  /** Its file has what the import would make, or nothing else can be made of it. One that cannot be read counts too: the job that takes it says why. */
  private def isReady(image: EncodedImage): Boolean =
    TexelFile.isOne(image.bytes) && (try {
      val file = TexelFile.open(image.name, image.bytes)
      file.hasMips || !BlockUnpacker.canUnpack(file.format)
    } catch {
      case _: IllegalArgumentException => true
    })

  /** BC7 gives 254 for 255 in most blocks */
  private val leastFullAlpha = 253.5 / 255
}
