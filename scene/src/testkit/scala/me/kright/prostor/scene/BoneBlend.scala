package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Placement}

/** What bones do to the vertices of a mesh, in doubles. */
final class BoneBlend(mesh: Mesh, bones: FlatArray[Placement]) {
  def position(i: Int): Pga3dPoint = blended(i)(bone => bone(mesh.positions(i)).toVectorUnsafe).toPointUnsafe

  /** not of unit length */
  def normal(i: Int): Pga3dVector = turned(i, mesh.surface.normal(i))

  def tangent(i: Int): Pga3dVector = turned(i, mesh.surface.tangent(i))

  private def turned(i: Int, direction: Pga3dVector): Pga3dVector = blended(i)(bone => bone.pose.sandwich(direction) * bone.scale)

  private def blended(i: Int)(by: Placement => Pga3dVector): Pga3dVector = {
    val stream = mesh.bones.nn
    (0 until 4).filter(stream.share(i, _) > 0).map(k => by(bones(stream.bone(i, k))) * stream.share(i, k)).foldLeft(Pga3dVector.zero)(_ + _)
  }
}
