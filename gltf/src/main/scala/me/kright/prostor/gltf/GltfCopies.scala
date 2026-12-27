package me.kright.prostor.gltf

import me.kright.arrayview.ArrayView2d
import me.kright.gametools.flatarray.{FlatArray, FlatBuffer, FlatDoubleSerializer}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.{*, given}
import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.gltf.json.InstancingJson
import me.kright.prostor.model.{AffineSplit, Placement}

import scala.collection.mutable

/**
 * The placements of `EXT_mesh_gpu_instancing`, in the space of a node. A placement has one scale, so a copy whose scale is not uniform takes
 * the mean one.
 *
 * @param mirrored are for the mesh mirrored by [[AffineSplit.mirrorX]]
 */
final class GltfCopies(val plain: FlatArray[Placement], val mirrored: FlatArray[Placement])

object GltfCopies {
  private val identity = identityMatrix(4)

  /** @param rest of the node: it goes into the placements, not into the meshes */
  def read(json: InstancingJson, rest: ArrayView2d[Double], accessors: GltfAccessors, limit: ByteLimit,
           notes: mutable.Growable[String], place: GltfPlace): GltfCopies = {
    def attribute(name: String, kind: String): GltfAccessor | Null =
      json.attributes.get(name).map(accessors.read(_, place / name, kind)).orNull

    val translations = attribute("TRANSLATION", "VEC3")
    val rotations = attribute("ROTATION", "VEC4")
    val scales = attribute("SCALE", "VEC3")
    val counts = Vector(translations, rotations, scales).collect { case accessor: GltfAccessor => accessor.count }
    if (counts.isEmpty) place.refuse("it has none of TRANSLATION, ROTATION and SCALE")
    if (counts.distinct.size > 1) place.refuse(s"its attributes have ${counts.mkString(", ")} elements, not the same number")

    val count = counts(0)
    place.checked(limit.take(count.toLong * summon[FlatDoubleSerializer[Placement]].size * java.lang.Double.BYTES))
    val plain = FlatBuffer[Placement]()
    val mirrored = FlatBuffer[Placement]()
    var flat, uneven = 0
    for (i <- FastRange(count)) {
      val scale = if (scales != null) Pga3dVector(scales(i, 0), scales(i, 1), scales(i, 2)) else Pga3dVector(1, 1, 1)
      if (GltfTransforms.isFlat(scale)) {
        flat += 1
      } else {
        val matrix = GltfTransforms.matrix(
          translation = if (translations != null) Pga3dVector(translations(i, 0), translations(i, 1), translations(i, 2)) else Pga3dVector(),
          rotation = if (rotations != null) {
            GltfTransforms.rotor(rotations(i, 0), rotations(i, 1), rotations(i, 2), rotations(i, 3), place / "ROTATION")
          } else Pga3dRotor.id,
          scale)
        val split = place.checked(AffineSplit.id.child(rest * matrix))
        val isMirrored = split.rest.determinant < 0
        if (!split.rest.equalsWithEps(if (isMirrored) AffineSplit.mirrorX else identity, 1e-5)) uneven += 1
        if (isMirrored) mirrored += split.place else plain += split.place
      }
    }
    if (flat > 0) notes += place.note(s"$flat of $count copies left out, their scale is 0")
    if (uneven > 0) notes += place.note(s"$uneven of $count copies have a scale that is not uniform, the mean one is taken")
    GltfCopies(FlatArray.from(plain), FlatArray.from(mirrored))
  }
}
