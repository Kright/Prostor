package me.kright.prostor.examples.town

import me.kright.prostor.model.{MapRole, Material, MaterialSlot, SlotMap, Texture}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

final case class PavingLook(noise: GpuTexture) derives GpuStruct

/** A ground whose picture is not seen to repeat: it has darker and lighter places, and some that many wheels have polished, which glint in the light of lamps. */
object PavingMaterial {
  val paving: MaterialType[PavingLook] = MaterialType("town paving", """
    Surface surface(SurfacePoint at, MaterialRow row, PavingLook own) {
      Surface s = standardSurface(at, row);
      vec3 wide = sampled(own.noise, worldUv(at, 47.0)).rgb;
      vec3 middle = sampled(own.noise, worldUv(at, 13.0).yx).rgb;
      s.color *= 0.74 + 0.34 * wide.g + 0.18 * middle.r;
      s.roughness = clamp(s.roughness - 0.38 * smoothstep(0.45, 0.8, middle.g), 0.3, 1.0);
      return s;
    }""") { (_, maps) => PavingLook(maps("noise")) }

  def apply(material: Material, noise: Texture): Material =
    material.copy(slot = MaterialSlot("town paving", numbers = Map.empty, maps = Map("noise" -> SlotMap(noise, MapRole.Data))))
}
