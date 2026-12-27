package me.kright.prostor.editor

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.loading.SceneSize
import me.kright.prostor.model.*
import me.kright.prostor.scene.GeometrySize

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What there is to know of a model that is loaded, counted once.
 *
 * @param notes  of the reader, the import and the scene: what they have ignored or changed
 * @param size   of its meshes and images, each once, though the scene may share them with other models */
private[editor] final class ModelFacts(val box: Pga3dAABB, val nodeCount: Int, val meshCount: Int, val versions: ArraySeq[VersionFacts], val materials: ArraySeq[MaterialFacts],
                       val size: SceneSize, val notes: ArraySeq[String])


/** The model with each mesh in its version of this number, or in its last one.
 *
 * @param triangles of all its parts and copies
 * @param error     metres of the model, the most that one of them is off the first */
private[editor] final case class VersionFacts(triangles: Long, error: Double) derives CanEqual


/** How many times a mesh stands in a model.
 *
 * @param scale of the largest */
private final case class MeshCopies(count: Long, scale: Double) {
  def and(scale: Double): MeshCopies = MeshCopies(count + 1, Math.max(this.scale, scale))
}


/** @param triangles that are painted with it, in the first version */
private[editor] final class MaterialFacts(val material: Material, val triangles: Long, val maps: ArraySeq[MapFacts])


/** @param use of the map: "colour" */
private[editor] final class MapFacts(val use: String, val image: TexelImage) {
  def bytes: Long = image.levels.map(_.byteSize).sum

  override def toString: String = s"$use ${image.width} × ${image.height} ${image.format.toString.toUpperCase}"
}


private[editor] object ModelFacts {
  /** @param notes besides those of the model: of the scene */
  def of(model: Model, notes: ArraySeq[String] = ArraySeq.empty): ModelFacts = {
    val meshes = mutable.LinkedHashMap[Mesh, MeshCopies]()
    val painted = mutable.LinkedHashMap[Material, Long]()
    model.visit { (place, _, part) =>
      if (part.use == MeshUse.Drawn) {
        meshes(part.mesh) = meshes.getOrElse(part.mesh, MeshCopies(0, 0)).and(place.scale)
        painted(part.material) = painted.getOrElse(part.material, 0L) + part.mesh.lods(0).indexCount / 3
      }
    }
    val versions = ArraySeq.tabulate(meshes.keysIterator.map(_.lods.size).maxOption.getOrElse(0)) { i =>
      def lodOf(mesh: Mesh): MeshLod = mesh.lods(Math.min(i, mesh.lods.size - 1))
      VersionFacts(meshes.map((mesh, copies) => copies.count * lodOf(mesh).indexCount / 3).sum, meshes.map((mesh, copies) => copies.scale * lodOf(mesh).error).max)
    }
    val materials = ArraySeq.from(painted.map((material, triangles) => new MaterialFacts(material, triangles, mapsOf(material))))
    val images = materials.flatMap(_.maps).distinctBy(map => if (map.image.content == null) map.image else map.image.content)
    val geometry = meshes.keysIterator.map(mesh => GeometrySize.of(mesh) + GeometrySize.ofMeshlets(mesh)).foldLeft(GeometrySize.zero)(_ + _)
    new ModelFacts(model.box, nodesOf(model.root) - 1, meshes.size, versions, materials, SceneSize(geometry, images.map(_.bytes).sum), model.notes ++ notes)
  }

  private def nodesOf(node: Node): Int = 1 + node.children.map(nodesOf).sum

  private def mapsOf(material: Material): ArraySeq[MapFacts] = {
    val maps = ArraySeq[(String, Texture | Null)](("colour", material.baseColorMap), ("normal", material.normalMap), ("surface", material.surfaceMap), ("occlusion", material.occlusionMap),
      ("emission", material.emissionMap))
    for ((use, texture) <- maps; image <- imageOf(texture)) yield new MapFacts(use, image)
  }

  private def imageOf(texture: Texture | Null): Option[TexelImage] = if (texture == null) None else texture.image match {
    case image: TexelImage => Some(image)
    case _ => None
  }
}
