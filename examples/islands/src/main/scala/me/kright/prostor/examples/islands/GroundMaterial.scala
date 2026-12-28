package me.kright.prostor.examples.islands

import me.kright.prostor.model.*
import me.kright.prostor.nature.Noise
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import java.lang.foreign.Arena

final case class GroundLook(noise: GpuTexture) derives GpuStruct

/** Meadows, heath, rock and sand by height and slope. The mesh is as coarse as 10 m; all that is finer is made here, of one picture of noise at four sizes. */
object GroundMaterial {
  val ground: MaterialType[GroundLook] = MaterialType("ground", s"""
    // other axes, so that two sizes of one noise never fall into step
    vec2 turned(vec2 p) { return vec2(0.83 * p.x - 0.56 * p.y, 0.56 * p.x + 0.83 * p.y); }

    Surface surface(SurfacePoint at, MaterialRow row, GroundLook own) {
      Surface s = standardSurface(at, row);
      float height = float(at.origin.y) + at.place.y;                   // `place` is from the origin of the frame
      vec2 p = vec2(at.origin.xz) + at.place.xz;
      vec3 wide = sampled(own.noise, p / 1130.0).rgb;
      vec3 middle = sampled(own.noise, turned(p) / 197.0).rgb;
      vec3 fine = sampled(own.noise, p / 23.0).rgb;
      float grain = 0.5 * (fine.b + sampled(own.noise, turned(p) / 9.7).b);

      // rock is seen from its sides: laid from above, the noise would be drawn out along a slope
      float byX = abs(at.normal.x) / max(abs(at.normal.x) + abs(at.normal.z), 1e-4);
      vec3 crag = mix(sampled(own.noise, vec2(p.x + 0.4 * height, 1.35 * height) / 140.0).rgb, sampled(own.noise, vec2(p.y - 0.4 * height, 1.35 * height) / 140.0).rgb, byX);
      vec3 chips = mix(sampled(own.noise, vec2(p.x, 1.2 * height) / 31.0).rgb, sampled(own.noise, vec2(p.y, 1.2 * height) / 31.0).rgb, byX);

      // the same as in `LandPicture`
      vec3 meadow = mix(${GroundColor.meadow}, ${GroundColor.dryMeadow}, smoothstep(0.30, 0.75, wide.r));
      meadow = mix(meadow, ${GroundColor.thicket}, 0.8 * smoothstep(0.45, 0.80, middle.r));
      vec3 heath = mix(${GroundColor.heath}, ${GroundColor.heather}, middle.b);
      vec3 rock = mix(${GroundColor.darkRock}, ${GroundColor.rock}, smoothstep(0.20, 0.80, 0.55 * crag.g + 0.45 * chips.g));
      vec3 sand = mix(${GroundColor.sand}, ${GroundColor.lightSand}, fine.g);

      // every border is frayed by noise
      float rough = middle.g - 0.5;
      float isHeath = smoothstep(110.0, 190.0, height + 70.0 * (wide.g - 0.5) + 30.0 * rough);
      float isRock = 1.0 - smoothstep(0.78, 0.88, at.normal.y + 0.16 * rough + 0.10 * (crag.g - 0.5));
      float isSand = 1.0 - smoothstep(2.6, 4.4, height + 3.0 * rough + 1.2 * (fine.g - 0.5));
      float isWet = 1.0 - smoothstep(0.0, 0.7, height);
      s.color = mix(mix(mix(meadow, heath, isHeath), rock, isRock), sand, isSand) * mix(1.0, 0.45, isWet) * (0.70 + 0.60 * grain);
      s.roughness = mix(0.95, 0.45, isWet);
      s.diffuseRoughness *= 1.0 - isWet;

      // tufts and cracks: how the noise leans
      vec2 uv = turned(p) / 9.7;
      vec2 texel = vec2(1.0 / 256.0, 0.0);
      vec2 lean = vec2(sampled(own.noise, uv + texel.xy).g - sampled(own.noise, uv - texel.xy).g, sampled(own.noise, uv + texel.yx).g - sampled(own.noise, uv - texel.yx).g);
      lean += 0.6 * isRock * (chips.gr - 0.5);
      s.normal = normalize(at.normal - vec3(lean.x, 0.0, lean.y) * mix(1.3, 0.5, isSand));
      return s;
    }""") { (_, maps) => GroundLook(maps("noise")) }

  /** Tiles of one node do not crack; those that are deep under water are left out.
   *
   * @param strip lies on them: coarser versions of the land under it would come through it */
  def land(hills: HeightMap, strip: Runway)(using Arena): Model = {
    // a ray knows no `surface` of the ground: it meets the picture
    val noise = Noise.image
    val side = hills.cell * (hills.columns - 1)
    val material = Material("ground", roughness = 0.95, diffuseRoughness = 0.9, baseColorMap = new Texture(LandPicture(hills, noise), Wrap.Clamp, Wrap.Clamp, smooth = true), uv = UvTransform(scale = Uv(1 / side, 1 / side)),
      slot = MaterialSlot("ground", numbers = Map.empty, maps = Map("noise" -> SlotMap(Noise.textureOf(noise), MapRole.Data))))
    Model(Node("land", parts = hills.tiles("land").filter(_.box.max.y > -3).map { tile =>
      MeshPart(tile, material, limits = if (strip.isOn(tile.box)) LodLimits(error = 0.005) else LodLimits.none)
    }))
  }
}
