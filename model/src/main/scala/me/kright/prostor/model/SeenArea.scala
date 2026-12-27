package me.kright.prostor.model

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** How much of a thing is seen along each axis of its node, m². From elsewhere it is `sqrt((x * d.x)² + (y * d.y)² + (z * d.z)²)`, which is
 * true for a disc and for a ball; a box seen by its corner has up to 1.7 times as much. */
final case class SeenArea(x: Double, y: Double, z: Double) derives CanEqual {
  /** of two things that do not hide each other */
  def +(other: SeenArea): SeenArea = SeenArea(x + other.x, y + other.y, z + other.z)

  /** of the same thing, so many times larger */
  def scaled(by: Double): SeenArea = SeenArea(x * by * by, y * by * by, z * by * by)
}


object SeenArea {
  /** of what is not seen at all */
  val none: SeenArea = SeenArea(0, 0, 0)

  def ball(diameter: Double): SeenArea = {
    val area = Math.PI / 4 * diameter * diameter
    SeenArea(area, area, area)
  }

  /** across z */
  def disc(diameter: Double): SeenArea = SeenArea(0, 0, Math.PI / 4 * diameter * diameter)

  /** Of the finest version: a closed mesh or a sheet, from whichever side more is seen. What hides behind another part is counted too. */
  def of(mesh: Mesh): SeenArea = {
    val missing = mesh.missing
    if (missing != null) return missing.seenArea

    val lod = mesh.lods(0)
    var ahead = SeenArea.none
    var behind = SeenArea.none
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 3) { i =>
      def corner(k: Int): Pga3dPoint = mesh.positions(mesh.indices(i + k))

      val twice = Pga3dVector.crossRightHanded(corner(1) - corner(0), corner(2) - corner(0))
      ahead += SeenArea(Math.max(twice.x, 0) / 2, Math.max(twice.y, 0) / 2, Math.max(twice.z, 0) / 2)
      behind += SeenArea(Math.max(-twice.x, 0) / 2, Math.max(-twice.y, 0) / 2, Math.max(-twice.z, 0) / 2)
    }
    SeenArea(Math.max(ahead.x, behind.x), Math.max(ahead.y, behind.y), Math.max(ahead.z, behind.z))
  }
}
