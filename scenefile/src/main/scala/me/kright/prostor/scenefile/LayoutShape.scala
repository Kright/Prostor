package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.{LinearColor, Material, SolidShape}

/** What a [[LayoutThing]] is without a model: a wall, a roof, a post of a scene in the rough. Things of equal shapes share one mesh.
 *
 * @param size    metres: width along the x of the thing, height, depth along its z
 * @param hasGrid lines a metre apart on every side, so that sizes are seen; the colour of `material` is a factor on it */
final case class LayoutShape(kind: SolidShape, size: Pga3dVector, material: LayoutMaterial = LayoutMaterial.none, hasGrid: Boolean = false) derives CanEqual {
  LayoutChecks.check(LayoutChecks.isAboveZero(size.x) && LayoutChecks.isAboveZero(size.y) && LayoutChecks.isAboveZero(size.z))(
    s"a $word of ${size.x} × ${size.y} × ${size.z} m: all are above 0")

  /** in the file */
  def word: String = LayoutShape.wordOf(kind)

  /** the whole of it, without the grid: grey clay where `material` says nothing */
  def look: Material = material.over(LayoutShape.clay)

  /** rounded to 0.1 mm, and never less than that; a number that changes by less stays */
  def resized(to: Pga3dVector): LayoutShape = {
    val next = Pga3dVector(LayoutRounding.size(size.x, to.x), LayoutRounding.size(size.y, to.y), LayoutRounding.size(size.z, to.z))
    if (next == size) this else copy(size = next)
  }
}


object LayoutShape {
  given CanEqual[LayoutShape | Null, LayoutShape | Null] = CanEqual.derived

  private val clay = Material("shape", baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 0.8)

  private def wordOf(kind: SolidShape): String = kind.toString.toLowerCase
}
