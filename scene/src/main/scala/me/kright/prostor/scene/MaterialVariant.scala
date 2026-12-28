package me.kright.prostor.scene

import me.kright.prostor.model.{LinearColor, MapRole, Material}

import scala.collection.immutable.ArraySeq

/** Which shaders of a [[MaterialType]] light a material, beside its [[MaterialCoverage]]: each of the last two is dearer than the first. */
enum MaterialVariant derives CanEqual {
  case Plain
  /** solid, and lit by the light on its other side too: dear for the loop over lamps */
  case Thin
  /** glass that lets each channel through by a share of its own; [[Plain]] glass has the mean of them */
  case Tinted
}


object MaterialVariant {
  def of(material: Material): MaterialVariant = MaterialCoverage.of(material) match {
    case MaterialCoverage.Opaque | MaterialCoverage.CutOut => if (material.diffuseTransmission > 0) Thin else Plain
    case MaterialCoverage.Blended => if (material.transmission > 0 && mayHaveHue(material)) Tinted else Plain
    case MaterialCoverage.Marking => Plain
  }

  def allOf(coverage: MaterialCoverage): ArraySeq[MaterialVariant] = coverage match {
    case MaterialCoverage.Opaque | MaterialCoverage.CutOut => ArraySeq(Plain, Thin)
    case MaterialCoverage.Blended => ArraySeq(Plain, Tinted)
    case MaterialCoverage.Marking => ArraySeq(Plain)
  }

  def hasHue(color: LinearColor): Boolean = color.r != color.g || color.g != color.b

  /** nobody looks into the texels of a map */
  private def mayHaveHue(material: Material): Boolean = {
    val slot = material.slot
    hasHue(material.baseColor) || material.baseColorMap != null || (slot != null && slot.maps.valuesIterator.exists(_.role == MapRole.Color))
  }
}
