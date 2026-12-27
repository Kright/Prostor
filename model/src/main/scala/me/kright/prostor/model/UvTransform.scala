package me.kright.prostor.model

/** Scales, then turns by `rotation` radians from u towards v, then moves: `KHR_texture_transform` of glTF, whose rotation has the other sign. */
final case class UvTransform(offset: Uv = Uv(0, 0), rotation: Double = 0, scale: Uv = Uv(1, 1)) derives CanEqual {
  def apply(uv: Uv): Uv = {
    val u = uv.u * scale.u
    val v = uv.v * scale.v
    val cos = Math.cos(rotation)
    val sin = Math.sin(rotation)
    Uv(cos * u - sin * v + offset.u, sin * u + cos * v + offset.v)
  }
}

object UvTransform {
  val identity: UvTransform = UvTransform()
}
