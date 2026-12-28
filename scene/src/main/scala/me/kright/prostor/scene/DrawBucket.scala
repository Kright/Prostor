package me.kright.prostor.scene

import me.kright.prostor.model.Material
import me.kright.prostor.vulkan.VulkanIndexType

/** What one call draws: objects that differ in their data alone.
 *
 * @param layer of markings */
final case class DrawBucket(materialType: String, coverage: MaterialCoverage, doubleSided: Boolean, wideIndices: Boolean, layer: Int = 0, variant: MaterialVariant = MaterialVariant.Plain) derives CanEqual {
  def indexType: VulkanIndexType = if (wideIndices) VulkanIndexType.UInt32 else VulkanIndexType.UInt16

  override def toString: String = {
    val sides = if (doubleSided) "two-sided" else "one-sided"
    s"$materialType, $coverage${if (coverage == MaterialCoverage.Marking) s" of the layer $layer" else ""}, $sides${if (variant == MaterialVariant.Plain) "" else s", ${variant.toString.toLowerCase}"}${if (wideIndices) ", indices of 32 bits" else ""}"
  }
}


object DrawBucket {
  /** whether things of a material that becomes the other go into another bucket */
  private[scene] def isOther(a: Material, b: Material): Boolean = {
    MaterialCoverage.of(a) != MaterialCoverage.of(b) || MaterialCoverage.layerOf(a) != MaterialCoverage.layerOf(b) || MaterialVariant.of(a) != MaterialVariant.of(b) || a.doubleSided != b.doubleSided
  }

  def of(mesh: PooledMesh, material: SceneMaterial): DrawBucket = {
    DrawBucket(material.materialType.name, MaterialCoverage.of(material.value), material.value.doubleSided, mesh.mesh.indices.wide,
      MaterialCoverage.layerOf(material.value), MaterialVariant.of(material.value))
  }
}
