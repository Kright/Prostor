package me.kright.prostor.gltf

/** How a run of vertices makes triangles; the formulas are those of the specification. */
enum TriangleMode derives CanEqual {
  case Separate, Strip, Fan

  /** how many corners three for a triangle the run gives */
  def cornerCount(vertices: Int): Long =
    this match {
      case Separate => vertices
      case Strip | Fan => 3L * Math.max(vertices - 2, 0)
    }

  /** the place in the run */
  def vertex(corner: Int): Int = {
    val triangle = corner / 3
    val side = corner % 3
    this match {
      case Separate => corner
      case Strip => if (side == 0) triangle else if (side == 1) triangle + 1 + triangle % 2 else triangle + 2 - triangle % 2
      case Fan => if (side == 2) 0 else triangle + 1 + side
    }
  }
}

object TriangleMode {
  /** null for points and lines */
  def of(code: Int, place: GltfPlace): TriangleMode | Null =
    code match {
      case 4 => Separate
      case 5 => Strip
      case 6 => Fan
      case 0 | 1 | 2 | 3 => null
      case _ => place.refuse(s"there is no mode $code")
    }

  given CanEqual[TriangleMode | Null, Null] = CanEqual.derived
}
