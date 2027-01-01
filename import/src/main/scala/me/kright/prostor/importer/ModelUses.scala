package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.*

import scala.collection.mutable

/** How large meshes and images are where a model draws them. */
private final class ModelUses(model: Model) {
  /** the largest that each mesh is drawn at with a material */
  private val scales = mutable.HashMap[(mesh: Mesh, material: Material), Double]()
  private val scaleOfMeshes = mutable.HashMap[Mesh, Double]()
  private val texels = new java.util.IdentityHashMap[TexelImage, Double]()
  private val metresOfUv = mutable.HashMap[Mesh, Double]()

  model.visit { (place, _, part) =>
    if (part.use == MeshUse.Drawn) {
      val use = (mesh = part.mesh, material = part.material)
      scales(use) = Math.max(scales.getOrElse(use, 0.0), place.scale)
    }
  }
  for ((use, scale) <- scales) {
    scaleOfMeshes(use.mesh) = Math.max(scaleOf(use.mesh), scale)
    addTexels(use.mesh, use.material, scale)
  }

  /** the largest that `mesh` is drawn at, 0 if it is not */
  def scaleOf(mesh: Mesh): Double = scaleOfMeshes.getOrElse(mesh, 0.0)

  /** A type of one's own may take its measure from the mesh, as a mirror does. */
  def isOfOwnSlot(mesh: Mesh): Boolean = scales.keysIterator.exists(use => (use.mesh eq mesh) && use.material.slot != null)

  /** Metres that a texel takes where it takes the most; 0 without uv, infinite for an image of a slot of one's own and for one that is not drawn. */
  def texelOf(image: TexelImage): Double = texels.getOrDefault(image, Double.PositiveInfinity)

  private def addTexels(mesh: Mesh, material: Material, scale: Double): Unit = {
    def add(texture: Texture | Null, metres: TexelImage => Double): Unit = if (texture != null) texture.image match {
      case image: TexelImage => texels.merge(image, metres(image), Math.max(_, _))
      case _: SourceImage => ()
    }

    val ofUv = scale * metresOfUv.getOrElseUpdate(mesh, ModelUses.metresOfUv(mesh))
    val repeats = Math.abs(material.uv.scale.u.toDouble * material.uv.scale.v)
    for (texture <- Seq(material.baseColorMap, material.normalMap, material.surfaceMap, material.emissionMap)) {
      add(texture, image => if (repeats > 0) ofUv / Math.sqrt(repeats * image.width * image.height) else 0)
    }
    val slot = material.slot
    if (slot != null) slot.maps.values.foreach(map => add(map.texture, _ => Double.PositiveInfinity))
  }
}

private object ModelUses {
  /** of the area; what is stretched more is seldom looked at */
  private inline val shareOfArea = 0.95
  private inline val stepsOfOctave = 8
  private inline val octaves = 64

  /** Metres that one of uv takes, both directions alike, on all but the most stretched of the surface. 0 without uv.
   * Of the version where it is the most: that of a tree far away may be one small picture among others that only its near ones read. */
  def metresOfUv(mesh: Mesh): Double = mesh.lods.map(metresOfUv(mesh, _)).max

  private def metresOfUv(mesh: Mesh, lod: MeshLod): Double = {
    // areas by the logarithm of their stretch
    val areas = new Array[Double](octaves * stepsOfOctave)
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 3) { i =>
      val (a, b, c) = (mesh.indices(i), mesh.indices(i + 1), mesh.indices(i + 2))
      val from = mesh.positions(a)
      val area = Pga3dVector.crossRightHanded(mesh.positions(b) - from, mesh.positions(c) - from).norm
      val (u, v) = (mesh.surface.u(a), mesh.surface.v(a))
      val ofUv = Math.abs((mesh.surface.u(b) - u) * (mesh.surface.v(c) - v) - (mesh.surface.u(c) - u) * (mesh.surface.v(b) - v))
      if (area > 0 && ofUv > 0) {
        val step = (0.5 * Math.log(area / ofUv) / Math.log(2) + octaves / 2) * stepsOfOctave
        areas(Math.clamp(Math.ceil(step).toLong, 0, areas.length - 1)) += area
      }
    }

    val wanted = areas.sum * shareOfArea
    if (wanted == 0) return 0
    var step = 0
    var sum = areas(0)
    while (sum < wanted) {
      step += 1
      sum += areas(step)
    }
    Math.pow(2, step.toDouble / stepsOfOctave - octaves / 2)
  }
}
