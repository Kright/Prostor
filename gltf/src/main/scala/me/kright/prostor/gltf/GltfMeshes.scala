package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.{GltfFile, PrimitiveJson}
import me.kright.prostor.model.{Mesh, MeshPart}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Meshes of the file, each made once: a primitive becomes a part. Primitives that differ only in material share a `Mesh`. */
final class GltfMeshes(file: GltfFile, accessors: GltfAccessors, materials: GltfMaterials, notes: mutable.Growable[String],
                       root: GltfPlace)(using Arena) {
  private val known = mutable.HashMap.empty[Int, ArraySeq[MeshPart]]
  private val made = mutable.HashMap.empty[(attributes: Map[String, Int], indices: Option[Int], mode: Int, uvSet: Int), Mesh]

  /** @param user the node that asks: errors name it, notes do not */
  def parts(index: Int, user: GltfPlace): ArraySeq[MeshPart] =
    known.getOrElseUpdate(index, {
      val json = user.element(file.meshes, index, "mesh")
      val name = json.name.getOrElse(s"mesh $index")
      val label = GltfPlace.label("mesh", index, json.name)
      if (json.primitives.exists(_.targets.nonEmpty)) notes += (root / label).note("morph targets left out")

      for {
        i <- json.primitives.indices.to(ArraySeq)
        part <- part(
          json.primitives(i),
          name = if (json.primitives.size == 1) name else s"$name/$i",
          place = user / label / s"primitive $i",
          notePlace = root / label / s"primitive $i")
      } yield part
    })

  private def part(json: PrimitiveJson, name: String, place: GltfPlace, notePlace: GltfPlace): Option[MeshPart] = {
    val mode = TriangleMode.of(json.mode, place)
    if (mode == null) {
      notes += notePlace.note("points or lines left out")
      return None
    }
    if (!json.attributes.contains("POSITION")) {
      notes += notePlace.note("left out, it has no POSITION")
      return None
    }

    val material = materials(json.material, place)
    if (material.hasMaps && !json.attributes.contains(s"TEXCOORD_${material.uvSet}")) {
      notes += notePlace.note(s"its material has maps, but there is no TEXCOORD_${material.uvSet}: uv are 0")
    }
    val mesh = made.getOrElseUpdate((json.attributes, json.indices, json.mode, material.uvSet),
      place.checked(GltfPrimitive(json, mode, material.uvSet, accessors, place).toMesh(name)))
    Some(MeshPart(mesh, material.material))
  }
}
