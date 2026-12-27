package me.kright.prostor.scene

import me.kright.prostor.vulkan.VulkanDevice

/** What a scene is made for at its start, so that no frame makes a buffer longer. Meshes and images past their bytes are refused by a [[SceneLimitException]]; objects and
 * materials past their counts are not: their tables double then.
 *
 * @param geometryBytes vertices, indices, colours and versions of meshes
 * @param imageBytes    of all textures; without a limit by default
 * @param vertexShare   of the geometry, for places and surfaces of vertices, 28 bytes each; the rest is for indices and colours. That of a world which stands
 *                      is `scene.geometry.taken.vertexShare`
 * @param objects       that stand at once, each part of each node at each place
 * @param materials     that are loaded at once
 * @param meshlets      as in [[SceneSizes]], for a scene that has them. Beside `geometryBytes` they take 8 bytes a version, and 11 a meshlet for each list of a set of views, twice as many
 *                      lists with [[Scene.skipsCovered]], in each frame in flight */
final case class SceneLimits(geometryBytes: Long, imageBytes: Long = Long.MaxValue, vertexShare: Double = 0.6,
                             objects: Int = 1 << 14, materials: Int = 1 << 10, meshlets: Int = 1 << 18) derives CanEqual {
  if (geometryBytes < SceneLimits.leastGeometryBytes) {
    throw new IllegalArgumentException(s"geometryBytes of a scene is $geometryBytes, it is ${SceneLimits.leastGeometryBytes} at least")
  }
  if (!(vertexShare > 0 && vertexShare < 1)) throw new IllegalArgumentException(s"vertexShare of a scene is $vertexShare, it is between 0 and 1")
  if (objects < 1 || materials < 1) throw new IllegalArgumentException(s"a scene for $objects objects and $materials materials")
  if (imageBytes < 0) throw new IllegalArgumentException(s"imageBytes of a scene is $imageBytes")

  /** what there is room for */
  val geometry: GeometrySize = {
    val versions = Math.min(geometryBytes / SceneLimits.versionShare / GeometrySize.versionBytes, GeometrySize.most.versions)
    val others = geometryBytes - versions * GeometrySize.versionBytes
    val vertices = (others * vertexShare / GeometrySize.vertexBytes).toLong
    GeometrySize(vertices, words = (others - vertices * GeometrySize.vertexBytes) / GeometrySize.wordBytes, versions)
  }
  if (geometry.vertices < 1 || geometry.vertices > GeometrySize.most.vertices || geometry.words > GeometrySize.most.words) {
    throw new IllegalArgumentException(s"geometryBytes of a scene is $geometryBytes and vertexShare $vertexShare, that is $geometry: at most ${GeometrySize.most} are possible")
  }

  private[scene] def sizes: SceneSizes = SceneSizes(geometry.vertices.toInt, geometry.words.toInt, geometry.versions.toInt, materials, objects, meshlets)
}


object SceneLimits {
  /** For a program that knows no number: this share of what the card has free for it now, 28 % of that for geometry, 1 GB of it at most. What is left is for shadows, rays, windows of
   * other sizes and other programs. For a card that shares the memory of the computer, as the Steam Deck does, it is a share of that. */
  def ofCard(share: Double = 0.5)(device: VulkanDevice): SceneLimits = {
    if (!(share > 0 && share <= 1)) throw new IllegalArgumentException(s"a share of $share of the memory of a card")
    val heap = device.allocator.heaps.filter(_.deviceLocal).maxBy(_.bytes)
    val bytes = Math.max(0, share * (heap.budgetBytes - heap.usedBytes))
    val geometry = Math.clamp(bytes * geometryShare, leastGeometryBytes.toDouble, mostOfCard)
    SceneLimits(geometryBytes = geometry.toLong, imageBytes = Math.max(0, bytes - geometry).toLong, objects = 1 << 18, materials = 1 << 14)
  }

  private[scene] def among(room: SceneSizes | SceneLimits): SceneLimits | Null = room match {
    case limits: SceneLimits => limits
    case _: SceneSizes => null
  }

  private[scene] def sizesOf(room: SceneSizes | SceneLimits): SceneSizes = room match {
    case limits: SceneLimits => limits.sizes
    case sizes: SceneSizes => sizes
  }

  private inline val geometryShare = 0.28
  private inline val mostOfCard = 1e9
  inline val leastGeometryBytes = 65_536L
  /** One part of so many is for versions: enough for meshes of 14 KB on the average with five versions each. */
  private inline val versionShare = 64L
}
