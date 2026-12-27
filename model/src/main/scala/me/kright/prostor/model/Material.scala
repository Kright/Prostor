package me.kright.prostor.model

/**
 * The metallic–roughness material of glTF. Shares from 0 to 1 are `opacity`, `transmission`, `metallic`, `roughness`, `diffuseRoughness`, `specular`, `diffuseTransmission`, its colour and
 * `occlusionStrength`; light is 0 and more. Another number is refused by its name.
 *
 * @param transmission above 0 is glass, whatever the state
 * @param diffuseRoughness 0 is Lambert; at 1 grains hide and light each other, as those of dry asphalt, concrete, soil: brighter where the light comes from the eye
 * @param specular     how much of its reflection a dielectric has, `specularFactor` of glTF: at 0 it mirrors nothing and all the light goes into the base; a metal keeps its own
 * @param diffuseTransmission      above 0 is a thin thing, a leaf, a blade of grass, cloth: this share of the light under its reflection leaves on the other side. It is lit by its
 *                                 normals alone, whichever side of a triangle looks at the light. Not for glass and what is `Blended`
 * @param diffuseTransmissionColor times `baseColor` and its map, 0 to 1
 * @param emission     cd/m²
 * @param surfaceMap   occlusion in R, roughness in G, metallic in B
 * @param occlusionMap occlusion in R; the import packs it into `surfaceMap`
 * @param slot         the material type of the program that draws it; the other fields stay for rays and for a renderer that does not know it
 */
final case class Material(name: String,
                          state: MaterialState = MaterialState.Opaque,
                          doubleSided: Boolean = false,
                          baseColor: LinearColor = LinearColor.white,
                          opacity: Double = 1,
                          transmission: Double = 0,
                          metallic: Double = 0,
                          roughness: Double = 0.5,
                          diffuseRoughness: Double = 0,
                          specular: Double = 1,
                          diffuseTransmission: Double = 0,
                          diffuseTransmissionColor: LinearColor = LinearColor.white,
                          emission: LinearColor = LinearColor.black,
                          baseColorMap: Texture | Null = null,
                          normalMap: Texture | Null = null,
                          normalScale: Double = 1,
                          surfaceMap: Texture | Null = null,
                          occlusionMap: Texture | Null = null,
                          occlusionStrength: Double = 1,
                          emissionMap: Texture | Null = null,
                          uv: UvTransform = UvTransform.identity,
                          slot: MaterialSlot | Null = null) derives CanEqual {
  Material.requireLight(name, "baseColor", baseColor)
  Material.requireShare(name, "opacity", opacity)
  Material.requireShare(name, "transmission", transmission)
  Material.requireShare(name, "metallic", metallic)
  Material.requireShare(name, "roughness", roughness)
  Material.requireShare(name, "diffuseRoughness", diffuseRoughness)
  Material.requireShare(name, "specular", specular)
  Material.requireShare(name, "diffuseTransmission", diffuseTransmission)
  Material.requireShare(name, "diffuseTransmissionColor", diffuseTransmissionColor.r)
  Material.requireShare(name, "diffuseTransmissionColor", diffuseTransmissionColor.g)
  Material.requireShare(name, "diffuseTransmissionColor", diffuseTransmissionColor.b)
  Material.requireLight(name, "emission", emission)
  Material.requireShare(name, "occlusionStrength", occlusionStrength)
  if (!normalScale.isFinite) Material.refuse(name, "normalScale", normalScale, "a finite number")
}


object Material {
  private def requireShare(name: String, what: String, value: Double): Unit = if (!(value >= 0 && value <= 1)) refuse(name, what, value, "from 0 to 1")

  /** the card has it in a `Float` */
  private def requireLight(name: String, what: String, color: LinearColor): Unit = {
    def isLight(value: Double): Boolean = value >= 0 && value <= Float.MaxValue
    if (!(isLight(color.r) && isLight(color.g) && isLight(color.b))) refuse(name, what, color, "0 and more")
  }

  private def refuse(name: String, what: String, value: Any, asked: String): Nothing = throw new IllegalArgumentException(s"material '$name': its $what is $value, not $asked")
}
