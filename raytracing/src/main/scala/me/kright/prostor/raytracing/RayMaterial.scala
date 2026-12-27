package me.kright.prostor.raytracing

import me.kright.prostor.model.{Material, MaterialSlot}
import me.kright.prostor.scene.MaterialType

/** Marks what mirrors the world: bodies of cars, their glass from outside. In all else it is the material it was; without rays, in a scene without
 * [[RayReflections]] too, it mirrors the sky. */
object RayMaterial {
  val name = "ray"

  def apply(material: Material): Material = {
    val slot = material.slot
    require(slot == null, s"material '${material.name}' has a type of its own, '${slot.nn.name}': let that be `isTraced`")
    material.copy(slot = MaterialSlot(name, Map.empty, Map.empty))
  }

  private[raytracing] val materialType: MaterialType[?] = MaterialType[NoParameters](name,
    "Surface surface(SurfacePoint at, MaterialRow row, NoParameters own) { return standardSurface(at, row); }", isTraced = true)((_, _) => NoParameters())
}
