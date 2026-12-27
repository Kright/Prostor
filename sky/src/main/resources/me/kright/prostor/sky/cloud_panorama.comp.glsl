// gives: void main()
// takes: cloud_air, cloud_march, cloud_panorama_push, cloud_ways, table

// Heaped clouds with the air before them, in one half of directions. What is behind is a clear sky with its air, so where that air is under the clouds the difference is
// here too
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy) + ivec2(0, push.firstRow);
  CloudField c = push.field.at[0];
  float side = float(imageSize(storages[push.target]).x);
  vec3 direction = cloudWayOf((vec2(texel) + 0.5) / side * 2.0 - 1.0);
  if (push.isLower != 0) direction.y = -direction.y;
  CloudSeen seen = cloudsAlong(c, direction, push.steps, 2.0 / side, push.reach);
  CloudAir air = cloudAirOf(push.air, c.linear, c.scale);

  vec3 light = vec3(0.0);
  vec3 added;
  if (seen.through < 1.0) {
    vec3 share = clear_airShare(c.sky, c.from, c.from + direction * seen.metres, added);
    light += seen.light * share + (1.0 - seen.through) * cloudAirAdded(air, share, added);
  }
  SkyEye eye = SkyDataRef(c.sky).at[0].eye;
  if (seen.through > 0.0 && air.sun < 1.0 && push.isLower == 0) {
    if (eye.height < c.base) {
      vec3 share = clear_airShare(c.sky, c.from, c.from + direction * cloudWayTo(eye.planet, eye.height, max(direction.y, 0.0), c.base), added);
      light += seen.through * (cloudAirAdded(air, share, added) - added);
    }
  }
  imageStore(storages[push.target], texel, vec4(light * c.scale, seen.through));
  if (push.hasMetres == 0 || (texel.x & 1) != 0 || (texel.y & 1) != 0) return;

  // where there is nothing: as far as clouds would be in the mean
  float height = max(eye.height, 0.5);
  float usual = clamp(abs(c.base + 0.25 * c.thickness - height) / max(abs(direction.y), 0.02), max(push.reach, 500.0), 40000.0);
  float share = clamp(8.0 * (1.0 - seen.through), 0.0, 1.0);
  imageStore(storages[push.metres], texel / 2, vec4(mix(usual, seen.metres, share), mix(1000.0, seen.spread, share), 0.0, 0.0));
}
