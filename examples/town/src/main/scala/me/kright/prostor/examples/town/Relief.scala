package me.kright.prostor.examples.town

import me.kright.prostor.model.{Material, Texture, Uv, UvTransform}

final case class Relief(color: Texture, normal: Texture) {
  /** @param metres that a picture is wide; the uv of [[Surfaces]] go up, those of a picture down */
  def material(name: String, metres: Double, roughness: Double): Material =
    Material(name, roughness = roughness, diffuseRoughness = 0.8, baseColorMap = color, normalMap = normal, uv = UvTransform(scale = Uv(1 / metres, -1 / metres)))
}
