package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.leaves.ShownTriangles

import java.lang.foreign.Arena

object OpenBorder {
  /** Where a surface ends: edges whose triangles all have one third corner, by places; so a sheet that has both its sides as triangles ends too.
   *
   * @return each a triangle without area, of the first corner and twice the second; null for a closed surface */
  def of(surface: ShownTriangles)(using Arena): ShownTriangles | Null = {
    val indices = surface.indices
    val placeOf = WideIndices.allocate(surface.mesh.positions.size)
    MeshoptCalls.generatePositionRemap(placeOf, surface.mesh.positions)

    def place(corner: Int): Int = placeOf(indices(corner))

    def lower(corner: Int): Int = Math.min(place(corner), place(next(corner)))

    // the edges from each place to those of larger numbers, by that number: it, then the corner where the edge begins
    val ends = new Array[Int](surface.mesh.positions.size + 1)
    for (corner <- FastRange(indices.size)) ends(lower(corner) + 1) += 1
    for (i <- FastRange(1, ends.length)) ends(i) += ends(i - 1)
    val filled = ends.clone
    val edges = new Array[Long](indices.size)
    for (corner <- FastRange(indices.size)) {
      val from = lower(corner)
      edges(filled(from)) = Math.max(place(corner), place(next(corner))).toLong << 32 | corner
      filled(from) += 1
    }

    val result = WideIndices.allocate(3 * indices.size)
    var count = 0
    for (from <- FastRange(ends.length - 1)) {
      java.util.Arrays.sort(edges, ends(from), ends(from + 1))
      var i = ends(from)
      while (i < ends(from + 1)) {
        val first = edges(i).toInt
        val third = place(next(next(first)))
        var isOpen = true
        val to = edges(i) >> 32
        while (i < ends(from + 1) && edges(i) >> 32 == to) {
          isOpen &&= place(next(next(edges(i).toInt))) == third
          i += 1
        }
        if (isOpen) {
          result(count) = indices(first)
          result(count + 1) = indices(next(first))
          result(count + 2) = indices(next(first))
          count += 3
        }
      }
    }
    if (count > 0) ShownTriangles(surface.mesh, WideIndices.part(result, first = 0, count)) else null
  }

  /** in its triangle */
  private def next(corner: Int): Int = if (corner % 3 == 2) corner - 2 else corner + 1
}
