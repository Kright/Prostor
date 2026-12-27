package me.kright.prostor.scene.bones

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.model.Mesh


/** Bounds of a mesh in any pose, without a look at its vertices: for each bone a box of those it moves. A vertex of several bones is a mean of the places that each of them
 * alone would give it, so it lies in any ball around all these boxes. */
private[scene] final class BoneBoxes(mesh: Mesh) {
  private val bones = mesh.bones.nn

  /** the highest number of a bone that moves something, and one more */
  val boneCount: Int = {
    var most = 0
    eachShare((_, bone) => most = Math.max(most, bone + 1))
    most
  }

  /** the least and the largest x, y and z of the vertices of each bone; the least is above the largest for a bone without any */
  private val sides: Array[Double] = {
    val found = Array.tabulate(6 * boneCount)(i => if (i % 6 < 3) Double.PositiveInfinity else Double.NegativeInfinity)

    def add(place: Int, value: Double): Unit = {
      found(place) = Math.min(found(place), value)
      found(place + 3) = Math.max(found(place + 3), value)
    }

    eachShare { (vertex, bone) =>
      add(6 * bone, mesh.positions.x(vertex))
      add(6 * bone + 1, mesh.positions.y(vertex))
      add(6 * bone + 2, mesh.positions.z(vertex))
    }
    found
  }

  // of the last [[find]]
  private var x, y, z, radius = 0.0
  /** the middles and the halves of the sides of the boxes, moved by the bones */
  private val moved = new Array[Double](6 * boneCount)
  private val low = new Array[Double](3)
  private val high = new Array[Double](3)

  /** around the centre of all boxes */
  def sphere: Pga3dSphere = Pga3dSphere(Pga3dPoint(x, y, z), radius)

  /** [[sphere]] is that of this pose, without an object
   *
   * @param rows the numbers of a [[BoneRow]] for each bone */
  def find(rows: Array[Float]): Unit = {
    java.util.Arrays.fill(low, Double.PositiveInfinity)
    java.util.Arrays.fill(high, Double.NegativeInfinity)
    for (bone <- FastRange(boneCount)) if (isUsed(bone)) move(bone, rows)

    x = 0.5 * (low(0) + high(0))
    y = 0.5 * (low(1) + high(1))
    z = 0.5 * (low(2) + high(2))
    var farthestSquare = 0.0
    for (bone <- FastRange(boneCount)) {
      if (isUsed(bone)) {
        val dx = Math.abs(moved(6 * bone) - x) + moved(6 * bone + 3)
        val dy = Math.abs(moved(6 * bone + 1) - y) + moved(6 * bone + 4)
        val dz = Math.abs(moved(6 * bone + 2) - z) + moved(6 * bone + 5)
        farthestSquare = Math.max(farthestSquare, dx * dx + dy * dy + dz * dz)
      }
    }
    radius = Math.sqrt(farthestSquare)
  }

  /** whether the bones that move something are at the same places in two poses */
  def standAlike(one: Array[Float], other: Array[Float]): Boolean = {
    var bone = 0
    while (bone < boneCount && (!isUsed(bone) || isAlike(bone, one, other))) bone += 1
    bone == boneCount
  }

  private def isAlike(bone: Int, one: Array[Float], other: Array[Float]): Boolean = {
    val first = bone * ModelBones.rowSize
    val end = first + ModelBones.rowSize
    java.util.Arrays.equals(one, first, end, other, first, end)
  }

  private def isUsed(bone: Int): Boolean = sides(6 * bone) <= sides(6 * bone + 3)

  private def move(bone: Int, rows: Array[Float]): Unit = {
    val x = 0.5 * (sides(6 * bone) + sides(6 * bone + 3))
    val y = 0.5 * (sides(6 * bone + 1) + sides(6 * bone + 4))
    val z = 0.5 * (sides(6 * bone + 2) + sides(6 * bone + 5))
    for (row <- FastRange(3)) {
      val first = bone * ModelBones.rowSize + 4 * row
      val m0 = rows(first)
      val m1 = rows(first + 1)
      val m2 = rows(first + 2)
      val middle = m0 * x + m1 * y + m2 * z + rows(first + 3)
      val half = Math.abs(m0) * (sides(6 * bone + 3) - x) + Math.abs(m1) * (sides(6 * bone + 4) - y) + Math.abs(m2) * (sides(6 * bone + 5) - z)
      moved(6 * bone + row) = middle
      moved(6 * bone + 3 + row) = half
      low(row) = Math.min(low(row), middle - half)
      high(row) = Math.max(high(row), middle + half)
    }
  }

  private inline def eachShare(inline body: (Int, Int) => Unit): Unit = {
    for (vertex <- FastRange(bones.size)) {
      for (k <- FastRange(4)) if (bones.share(vertex, k) > 0) body(vertex, bones.bone(vertex, k))
    }
  }
}
