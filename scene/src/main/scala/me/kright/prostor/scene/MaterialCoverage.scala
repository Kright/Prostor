package me.kright.prostor.scene

import me.kright.prostor.model.{Material, MaterialState}

/** Which passes draw a material.
 *
 * @param isSolid has a depth of its own, so two versions may share the samples of a pixel */
enum MaterialCoverage(val isSolid: Boolean) derives CanEqual {
  case Opaque extends MaterialCoverage(isSolid = true)
  case CutOut extends MaterialCoverage(isSolid = true)
  /** over the light of the first two, writes no depth; the engine sorts it by the layer, not by the distance */
  case Marking extends MaterialCoverage(isSolid = false)
  /** glass too, whatever its state */
  case Blended extends MaterialCoverage(isSolid = false)
}


object MaterialCoverage {
  /** of [[MaterialState.Marking]], 0 for all else */
  def layerOf(material: Material): Int = material.state match {
    case MaterialState.Marking(layer) if material.transmission == 0 => layer
    case _ => 0
  }

  def of(material: Material): MaterialCoverage = material.state match {
    case _ if material.transmission > 0 => Blended
    case MaterialState.Opaque => Opaque
    case MaterialState.CutOut(_) => CutOut
    case MaterialState.Blended => Blended
    case MaterialState.Marking(_) => Marking
  }

  /** Lit by the light on its other side too. That is dear for the loop over lamps, so such things have shaders of their own; what is blended has none. */
  def isThin(material: Material): Boolean = material.diffuseTransmission > 0 && of(material).isSolid

  /** whether cut-outs of both materials of a type let light through at the same places */
  def areHolesEqual(a: Material, b: Material): Boolean = {
    a.state == b.state && a.opacity == b.opacity && a.uv == b.uv && (a.baseColorMap eq b.baseColorMap)
  }
}
