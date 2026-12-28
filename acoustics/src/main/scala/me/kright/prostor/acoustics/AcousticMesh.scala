package me.kright.prostor.acoustics

import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What stands and stops sound. Light: a quarter of a kilometre around needs some ten thousand triangles.
 *
 * @param name of [[me.kright.prostor.sound.SoundWorld.explain]]: "behind `houses`" */
final class AcousticMesh(val name: String, val parts: ArraySeq[AcousticPart]) {
  def triangles: Int = parts.iterator.map(_.triangles.size).sum
}


object AcousticMesh {
  private given CanEqual[me.kright.gametools.flatarray.FlatArray[Placement] | Null, Null] = CanEqual.derived

  /** metres that a version may be off the finest */
  private inline val coarse = 0.5
  /** metres: what is smaller stops nothing */
  private inline val smallest = 1.0
  private inline val ownName = "acoustic"

  /** Parts whose use is `MeshUse.Acoustic` and all that lies in nodes named `acoustic`, as they are; if there are none, of all that is drawn the coarsest versions that are off by half a metre
   * at most, without what is smaller than a metre, markings, dust and what bends. */
  def of(model: Model, name: String | Null = null, materialOf: Material => AcousticMaterial = AcousticMaterial.of): AcousticMesh = {
    val (own, drawn) = (new ArrayBuffer[AcousticPart], new ArrayBuffer[AcousticPart])

    def visit(node: Node, parent: Placement, isWithinOwn: Boolean): Unit = {
      val place = parent * node.place
      val isOwn = isWithinOwn || node.name == ownName
      val copies = node.copies
      val places = if (copies == null) ArraySeq(place) else copies.iterator.map(place * _).to(ArraySeq)
      for (part <- node.parts; at <- places) {
        if (part.use == MeshUse.Acoustic || (isOwn && part.use == MeshUse.Drawn)) own += AcousticPart(part.mesh, materialOf(part.material), at)
        else if (part.use == MeshUse.Drawn && own.isEmpty && stops(part, at)) drawn += AcousticPart(part.mesh, materialOf(part.material), at, lodOf(part.mesh, at.scale))
      }
      node.children.foreach(visit(_, place, isOwn))
    }

    visit(model.root, Placement.id, isWithinOwn = false)
    new AcousticMesh(if (name == null) model.root.name else name, ArraySeq.from(if (own.isEmpty) drawn else own))
  }

  private def stops(part: MeshPart, place: Placement): Boolean = {
    val material = part.material
    val isSolid = material.transmission > 0 || material.state == MaterialState.Opaque || material.state.isInstanceOf[MaterialState.CutOut]
    val size = part.mesh.box.max - part.mesh.box.min
    isSolid && part.mesh.bones == null && Math.max(size.x, Math.max(size.y, size.z)) * place.scale >= smallest
  }

  private def lodOf(mesh: Mesh, scale: Double): Int = Math.max(0, mesh.lods.lastIndexWhere(_.error * scale <= coarse))
}
