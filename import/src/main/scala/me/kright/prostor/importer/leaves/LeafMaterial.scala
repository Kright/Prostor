package me.kright.prostor.importer.leaves

import me.kright.prostor.model.{Material, MaterialState}

import scala.collection.immutable.ArraySeq

/**
 * What the materials of a mesh let its leaves be.
 *
 * @param opacityOf which share of these triangles is there
 */
final class LeafMaterial(val isTwoSided: Boolean, val opacityOf: ShownTriangles => Double)

object LeafMaterial {
  given CanEqual[LeafMaterial | Null, Null] = CanEqual.derived

  /** @return null if one of them is for a body: neither cut out nor seen from both sides; the opacity is that of the first */
  def of(materials: ArraySeq[Material], masks: CutOutMasks): LeafMaterial | Null =
    if (materials.isEmpty || !materials.forall(material => material.doubleSided || isCutOut(material))) null
    else LeafMaterial(isTwoSided = materials.forall(_.doubleSided), masks.shareOf(materials.head, _))

  private def isCutOut(material: Material): Boolean = material.state match {
    case MaterialState.CutOut(_) => true
    case _ => false
  }
}
