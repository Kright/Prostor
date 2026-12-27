package me.kright.prostor.scene.gpu

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.scene.{LodVersion, MaterialRow, VersionMeshlets, VertexColor, VertexPosition, VertexSurface, given}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanCommandList, VulkanIndexBuffer}

import scala.compiletime.uninitialized

/** The buffers of a scene as one list reads them. Held and not asked for again: a later list may have been given the copies into longer
 * ones, and it runs after this one. They outlive this list, for whoever closes them began to count after it. */
final class SceneBuffers private[scene](tables: SceneTables) {
  private val types = tables.materials.parameters
  private val ofTypes = new Array[VulkanBuffer[?]](types.length)

  var bounds: VulkanBuffer[ObjectBounds] = uninitialized
  var places: VulkanBuffer[ObjectPlace] = uninitialized
  var extras: VulkanBuffer[ObjectExtra] = uninitialized
  /** good if [[SceneSelection.hasLods]] */
  var lods: VulkanBuffer[ObjectLod] = uninitialized
  var versions: VulkanBuffer[LodVersion] = uninitialized
  /** null in a scene without meshlets */
  private[scene] var versionMeshlets: VulkanBuffer[VersionMeshlets] | Null = null
  var positions: VulkanBuffer[VertexPosition] = uninitialized
  var surfaces: VulkanBuffer[VertexSurface] = uninitialized
  /** of both widths, and colours: [[GeometryPool.indices]] */
  var indices: VulkanIndexBuffer = uninitialized
  var materials: VulkanBuffer[MaterialRow] = uninitialized

  def colors: GpuAddress[VertexColor] = GpuAddress(indices.address.bits)

  /** The parameters of a type of one's own. The standard one has none and gets a buffer it does not read, for a push refuses an address of 0. */
  def ownOf(materialType: String): VulkanBuffer[?] = {
    var i = 0
    while (i < types.length) {
      if (types(i).materialType.name == materialType) return ofTypes(i)
      i += 1
    }
    materials
  }

  private[scene] def complete(list: VulkanCommandList): Unit = {
    val objects = tables.objects
    bounds = objects.bounds.complete(list)
    places = objects.places.complete(list)
    extras = objects.extras.complete(list)
    lods = objects.lods.complete(list)
    val geometry = tables.geometry
    versions = geometry.versions.complete(list)
    val ofMeshlets = geometry.versionMeshlets
    if (ofMeshlets != null) versionMeshlets = ofMeshlets.complete(list)
    positions = geometry.positions.complete(list)
    surfaces = geometry.surfaces.complete(list)
    indices = geometry.indices.complete(list)
    materials = tables.materials.rows.complete(list)
    for (i <- FastRange(types.length)) ofTypes(i) = types(i).values.complete(list)
  }

  /** the next bracket of `list` draws, and some of them may have been changed by a bracket before it */
  private[scene] def declareReads(list: VulkanCommandList): Unit = {
    list.reads(places).reads(extras).reads(materials).reads(versions).reads(positions).reads(surfaces)
    for (i <- FastRange(ofTypes.length)) list.reads(ofTypes(i))
  }
}
