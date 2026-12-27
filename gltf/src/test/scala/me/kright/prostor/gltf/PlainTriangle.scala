package me.kright.prostor.gltf

/** @param corners x, y, z of three corners in the space of the scene, the front counter-clockwise */
final case class PlainTriangle(node: String, corners: Vector[Double]) derives CanEqual {
  def distanceTo(other: PlainTriangle): Double =
    corners.lazyZip(other.corners).map((a, b) => Math.abs(a - b)).max
}
