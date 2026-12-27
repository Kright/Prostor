package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import java.lang.foreign.Arena

/** @param side metres of the square that `depths` shows, around zero */
final case class SeaLook(seconds: Float, side: Float, depths: GpuTexture, noise: GpuTexture) derives GpuStruct

/** One flat square with waves in its normals. A wave that gets finer than a pixel goes from the normal over into roughness, so far water shines wide and does not flicker. */
object SeaMaterial {
  /** metres, the deepest that a picture of depths tells */
  val deepest = 45.0

  val sea: MaterialType[SeaLook] = MaterialType("sea", s"""
    // xy: the slope of one train of waves; z: the square of what of its slope is finer than a pixel
    vec3 wave(vec2 p, float turn, float length, float steep, float seconds, float pixel) {
      vec2 way = vec2(cos(turn), sin(turn));
      float k = 6.2831853 / length;
      float seen = 1.0 - smoothstep(0.12, 0.45, pixel / length);
      float phase = k * dot(p, way) - sqrt(9.81 * k) * seconds;         // long waves are faster, as in deep water
      return vec3(way * (steep * seen * cos(phase)), steep * steep * 0.5 * (1.0 - seen * seen));
    }

    Surface surface(SurfacePoint at, MaterialRow row, SeaLook own) {
      Surface s = standardSurface(at, row);
      vec2 p = vec2(at.origin.xz) + at.place.xz;
      float pixel = max(length(dFdx(at.place.xz)), length(dFdy(at.place.xz)));
      float t = own.seconds;
      float depth = $deepest * pow(sampled(own.depths, p / own.side + 0.5).r, 2.0);

      vec2 q = p + 9.0 * (sampled(own.noise, p / 160.0).rg - 0.5);      // no train is straight
      vec3 w = wave(q, 0.35, 41.0, 0.030, t, pixel) + wave(q, 0.95, 27.3, 0.034, t, pixel) + wave(q, -0.25, 17.9, 0.040, t, pixel)
        + wave(q, 1.45, 11.7, 0.044, t, pixel) + wave(q, 0.05, 7.9, 0.050, t, pixel) + wave(q, 0.70, 5.1, 0.055, t, pixel)
        + wave(q, -0.80, 3.3, 0.055, t, pixel) + wave(q, 1.15, 2.1, 0.055, t, pixel) + wave(q, 0.30, 1.37, 0.055, t, pixel);
      float gust = (sampled(own.noise, p / 900.0 + 0.002 * t).r - 0.5) * (1.0 - smoothstep(3.0, 25.0, pixel));
      float strength = mix(0.35, 1.0, smoothstep(0.0, 9.0, depth)) * (0.85 + 1.4 * gust);
      s.normal = normalize(vec3(-w.x * strength, 1.0, -w.y * strength));
      s.roughness = sqrt(sqrt(clamp(0.0025 + 2.0 * w.z * strength * strength, 0.0, 1.0)));

      vec3 water = mix(vec3(0.004, 0.022, 0.036), vec3(0.045, 0.205, 0.190), exp(-0.17 * depth));
      water = mix(water, vec3(0.34, 0.33, 0.22), exp(-0.95 * depth));   // the sand is seen through it
      float lace = sampled(own.noise, q / 23.0 + vec2(0.012, 0.007) * t).g + 0.6 * sampled(own.noise, q / 7.0 - vec2(0.02, 0.013) * t).b;
      float swash = depth + 0.55 * sin(0.8 * t + 9.0 * sampled(own.noise, p / 300.0).r);
      float foam = (1.0 - smoothstep(0.15, 1.3, swash)) * smoothstep(0.74, 1.0, lace);
      s.color = mix(water, vec3(0.75), foam);
      s.roughness = mix(s.roughness, 0.9, foam);
      return s;
    }""") { (slot, maps) => SeaLook(seconds = 0, slot.numbers("side").toFloat, maps("depths"), maps("noise")) }

  /** as far as the eye reaches; the picture of depths goes on beyond its edges as it is there */
  def water(hills: HeightMap, half: Double)(using Arena): Model = {
    val side = 1024
    val depths = RawImage("depths", side, side) { (x, y) =>
      val depth = -hills.height(((x + 0.5) / side * 2 - 1) * half, ((y + 0.5) / side * 2 - 1) * half)
      0xff << 24 | (255 * Math.sqrt(Math.clamp(depth / deepest, 0.0, 1.0))).round.toInt << 16
    }
    val far = 60_000.0
    val square = SolidMesh.pane("sea", Pga3dPoint(-far, 0, far), Pga3dPoint(far, 0, far), Pga3dPoint(far, 0, -far), Pga3dPoint(-far, 0, -far))
    Model(square, Material("sea", baseColor = LinearColor(0.004, 0.022, 0.036), roughness = 0.1, slot = MaterialSlot("sea", Map("side" -> 2 * half), Map(
      "depths" -> SlotMap(new Texture(depths, Wrap.Clamp, Wrap.Clamp, smooth = true), MapRole.Data), "noise" -> SlotMap(Noise.texture, MapRole.Data)))))
  }
}
