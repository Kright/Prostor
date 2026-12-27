package me.kright.prostor.gltf

import me.kright.prostor.model.Material

/** @param uvSet the n of the TEXCOORD_n that all its maps read */
final class GltfMaterial(val material: Material, val uvSet: Int) {
  def hasMaps: Boolean =
    material.baseColorMap != null || material.normalMap != null || material.surfaceMap != null || material.occlusionMap != null ||
      material.emissionMap != null
}
