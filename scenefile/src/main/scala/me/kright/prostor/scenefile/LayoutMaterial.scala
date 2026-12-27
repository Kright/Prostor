package me.kright.prostor.scenefile

import me.kright.prostor.model.{LinearColor, Material}

/** What of a material is another one than in the file of the model, or of a box; null: as it is there.
 *
 * @param color    linear; a factor on a texture
 * @param emission cd/m² */
final case class LayoutMaterial(color: LinearColor | Null = null,
                                roughness: Double | Null = null,
                                metallic: Double | Null = null,
                                emission: LinearColor | Null = null) derives CanEqual {
  LayoutChecks.check(LayoutChecks.isLight(color))(s"a material of the color $color: linear, 0 and more")
  LayoutChecks.check(LayoutChecks.isShare(roughness))(s"a material of the roughness $roughness: from 0 to 1")
  LayoutChecks.check(LayoutChecks.isShare(metallic))(s"a material that is metallic by $metallic: from 0 to 1")
  LayoutChecks.check(LayoutChecks.isLight(emission))(s"a material of the emission $emission: cd/m², 0 and more")

  def over(material: Material): Material = material.copy(
    baseColor = if (color == null) material.baseColor else color,
    roughness = if (roughness == null) material.roughness else roughness,
    metallic = if (metallic == null) material.metallic else metallic,
    emission = if (emission == null) material.emission else emission)
}


object LayoutMaterial {
  /** nothing is another */
  val none: LayoutMaterial = LayoutMaterial()
}
