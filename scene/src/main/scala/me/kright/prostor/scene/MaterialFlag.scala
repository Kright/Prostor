package me.kright.prostor.scene

/** A bit of [[MaterialRow]]`.flags`.
 *
 * @param glsl a function of a `MaterialRow` that tells it */
enum MaterialFlag(val glsl: String) derives CanEqual {
  /** alpha below the threshold is a hole */
  case CutOut extends MaterialFlag("isCutOut")
  /** alpha is how much is seen; without this flag and [[CutOut]] it counts as 1 */
  case Blended extends MaterialFlag("isBlended")
  case DoubleSided extends MaterialFlag("isDoubleSided")
  // where a map is absent its index is that of a white texel
  case BaseColorMap extends MaterialFlag("hasBaseColorMap")
  case NormalMap extends MaterialFlag("hasNormalMap")
  case SurfaceMap extends MaterialFlag("hasSurfaceMap")
  case EmissionMap extends MaterialFlag("hasEmissionMap")
  /** light comes through to its other side: `through` of the row holds a share and a colour */
  case Thin extends MaterialFlag("isThin")

  val bit: Int = 1 << ordinal
}
