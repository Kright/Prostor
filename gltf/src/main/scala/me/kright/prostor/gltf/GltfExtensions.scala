package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.GltfFile

object GltfExtensions {
  inline val quantization = "KHR_mesh_quantization"
  inline val textureTransform = "KHR_texture_transform"
  inline val emissiveStrength = "KHR_materials_emissive_strength"
  inline val transmission = "KHR_materials_transmission"
  inline val specular = "KHR_materials_specular"
  inline val diffuseTransmission = "KHR_materials_diffuse_transmission"
  inline val textureDds = "MSFT_texture_dds"
  inline val instancing = "EXT_mesh_gpu_instancing"

  val ofMaterials: Set[String] = Set(emissiveStrength, transmission, specular, diffuseTransmission)

  private val read = ofMaterials ++ Set(quantization, textureTransform, textureDds, instancing)

  private val compressions = Set("KHR_draco_mesh_compression", "EXT_meshopt_compression", "KHR_meshopt_compression",
    "KHR_texture_basisu", "EXT_texture_webp", "EXT_texture_avif")

  def refuseUnknown(file: GltfFile, place: GltfPlace): Unit = {
    val unknown = file.extensionsRequired.filterNot(read.contains)
    val (compressed, others) = unknown.partition(compressions.contains)
    if (compressed.nonEmpty) {
      place.refuse(s"it needs ${compressed.mkString(", ")}, which is not read: write it again with gltf-transform, without compression")
    }
    if (others.nonEmpty) place.refuse(s"it needs ${others.mkString(", ")}, which is not read")
  }

  /** those that no material names: a material tells of its own */
  def ignored(file: GltfFile): Set[String] =
    file.extensionsUsed.toSet -- read -- file.materials.iterator.flatMap(_.extensions.names)
}
