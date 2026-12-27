package me.kright.prostor.model

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}

/** What is around the vertices of a mesh, found anew without an object whenever they move. */
final class VertexBounds {
  private var minX, minY, minZ, maxX, maxY, maxZ = 0.0
  private var radius = 0.0

  def box: Pga3dAABB = Pga3dAABB(Pga3dPoint(minX, minY, minZ), Pga3dPoint(maxX, maxY, maxZ))

  /** around the centre of the box, up to the farthest vertex */
  def sphere: Pga3dSphere = Pga3dSphere(Pga3dPoint(0.5 * (minX + maxX), 0.5 * (minY + maxY), 0.5 * (minZ + maxZ)), radius)

  /** What is not finite is refused, and the bounds stay as they were.
   *
   * @param owner of the positions, for the message */
  def find(positions: PositionStream, owner: Mesh): Unit = {
    var lowX, lowY, lowZ = Double.PositiveInfinity
    var highX, highY, highZ = Double.NegativeInfinity
    for (i <- FastRange(positions.size)) {
      val x = positions.x(i)
      val y = positions.y(i)
      val z = positions.z(i)
      if (!(x.isFinite && y.isFinite && z.isFinite)) {
        throw IllegalArgumentException(s"$owner: vertex $i is not finite, ($x, $y, $z)")
      }
      if (x < lowX) lowX = x
      if (y < lowY) lowY = y
      if (z < lowZ) lowZ = z
      if (x > highX) highX = x
      if (y > highY) highY = y
      if (z > highZ) highZ = z
    }
    minX = lowX
    minY = lowY
    minZ = lowZ
    maxX = highX
    maxY = highY
    maxZ = highZ

    val centerX = 0.5 * (lowX + highX)
    val centerY = 0.5 * (lowY + highY)
    val centerZ = 0.5 * (lowZ + highZ)
    var farthestSquare = 0.0
    for (i <- FastRange(positions.size)) {
      val dx = positions.x(i) - centerX
      val dy = positions.y(i) - centerY
      val dz = positions.z(i) - centerZ
      val square = dx * dx + dy * dy + dz * dz
      if (square > farthestSquare) farthestSquare = square
    }
    radius = Math.sqrt(farthestSquare)
  }
}
