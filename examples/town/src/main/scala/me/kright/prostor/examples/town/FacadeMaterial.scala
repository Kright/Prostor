package me.kright.prostor.examples.town

import me.kright.prostor.model.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

final case class FacadeLook(noise: GpuTexture) derives GpuStruct

/** Walls and what is on them, a [[Finish]] by the alpha of the vertices: old plaster, joints of stones, boards. The uv are metres along the wall and up. */
object FacadeMaterial {
  val facade: MaterialType[FacadeLook] = MaterialType("town facade", s"""
    // 1 in a joint; as wide as a pixel at least, and paler then
    float joint(float x, float every, float half_, float pixel) {
      float away = abs(fract(x / every + 0.5) - 0.5) * every;
      float wide = max(half_, 0.5 * pixel);
      return (1.0 - smoothstep(0.5 * wide, 1.5 * wide, away)) * half_ / wide;
    }

    Surface surface(SurfacePoint at, MaterialRow row, FacadeLook own) {
      int finish = int(at.color.a * ${Surfaces.finishes}.0);
      float wet = clamp((fract(at.color.a * ${Surfaces.finishes}.0) - 0.1) / 0.8, 0.0, 1.0);      // under a sill
      at.color.a = 1.0;
      Surface s = standardSurface(at, row);
      vec2 p = at.uv;
      float pixel = max(length(dFdx(p)), length(dFdy(p)));
      vec3 wide = sampled(own.noise, p / vec2(7.3, 11.0)).rgb;
      vec3 fine = sampled(own.noise, p / 1.7).rgb;
      vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), at.normal) + vec3(1e-5, 0.0, 0.0));
      float isWall = step(abs(at.normal.y), 0.5);
      vec3 stain = vec3(0.62, 0.56, 0.48);

      if (finish == ${Finish.Plaster.ordinal} || finish == ${Finish.Ashlar.ordinal}) {
        vec3 grain = sampled(own.noise, p / 0.45).rgb;
        s.color *= 0.98 + 0.07 * (wide.r - 0.5) + 0.12 * (grain.b - 0.5) + 0.05 * (fine.b - 0.5);
        // what cars throw up at the foot, and rain that ran from the sills
        float streaks = sampled(own.noise, p / vec2(0.8, 19.0)).g;
        s.color *= mix(vec3(1.0), stain, isWall * (0.35 * smoothstep(1.1, 0.1, p.y + 0.6 * fine.r) + 0.75 * wet * wet * smoothstep(0.45, 0.85, streaks)));
        s.normal = normalize(s.normal + 0.10 * ((grain.b - 0.5) * right + (grain.g - 0.5) * vec3(0.0, 1.0, 0.0)) * isWall);
      }
      if (finish == ${Finish.Ashlar.ordinal} && isWall > 0.5) {
        float across = joint(p.y, 0.44, 0.018, pixel);
        float upright = joint(p.x + 0.55 * mod(floor(p.y / 0.44), 2.0), 1.1, 0.012, pixel);
        s.color *= 1.0 - 0.6 * max(across, upright);
        float side = fract(p.y / 0.44 + 0.5) - 0.5;
        s.normal = normalize(s.normal - 0.5 * across * sign(side) * vec3(0.0, 1.0, 0.0));
      }
      else if (finish == ${Finish.Stone.ordinal}) s.color *= 0.97 + 0.07 * (wide.g - 0.5) + 0.08 * (fine.b - 0.5);
      else if (finish == ${Finish.Paint.ordinal}) { s.color *= 0.97 + 0.06 * fine.g; s.roughness = 0.42; }
      else if (finish == ${Finish.Slats.ordinal}) {
        float slat = fract(p.y / 0.065);
        float faded = clamp(1.5 - pixel / 0.03, 0.0, 1.0);
        s.color *= mix(0.8, 0.55 + 0.5 * slat, faded);
        s.normal = normalize(s.normal + 0.5 * faded * (slat - 0.2) * vec3(0.0, 1.0, 0.0) * isWall);
        s.roughness = 0.55;
      }
      else if (finish == ${Finish.Flowers.ordinal}) {
        float bloom = sampled(own.noise, p / 0.37).b;
        float leaves = sampled(own.noise, p.yx / 0.29 + 0.3).b;
        s.color = mix(vec3(0.05, 0.12, 0.025) * (0.4 + 1.3 * leaves), s.color, smoothstep(0.50, 0.62, bloom));
        s.normal = normalize(s.normal + 1.6 * (vec3(bloom, leaves, fine.g) - 0.5));
      }
      else if (finish == ${Finish.Brick.ordinal}) {
        float rows_ = max(joint(p.y, 0.08, 0.006, pixel), joint(p.x + 0.125 * mod(floor(p.y / 0.08 + 0.5), 2.0), 0.25, 0.006, pixel));
        s.color = mix(s.color * (0.6 + 0.8 * fine.b), vec3(0.4, 0.37, 0.32), 0.7 * rows_);
      }
      else if (finish == ${Finish.Iron.ordinal}) { s.roughness = 0.45; s.color *= 0.8 + 0.4 * fine.g; }
      return s;
    }""") { (_, maps) => FacadeLook(maps("noise")) }

  def material(noise: Texture): Material = Material("facade", roughness = 0.92, diffuseRoughness = 0.6,
    slot = MaterialSlot("town facade", numbers = Map.empty, maps = Map("noise" -> SlotMap(noise, MapRole.Data))))
}
