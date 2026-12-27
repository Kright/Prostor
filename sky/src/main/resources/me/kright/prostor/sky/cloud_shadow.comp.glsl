// gives: void main()
// takes: cloud_shadow_push, cloud_shape, sky_numbers, table

// What a tile of the clouds leaves of the light of the sun or the moon, times the share of that light, for the places of its base, and up to which share of the height they stand on that way
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy) + ivec2(0, push.firstRow);
  CloudField c = push.field.at[0];
  vec2 at = (vec2(texel) + 0.5) / float(imageSize(storages[push.target]).x) * cloudTile;
  float rise = max(c.toLight.y, 0.03);
  vec2 aside = normalize(c.toLight.xz + 1e-6) * sqrt(max(1.0 - rise * rise, 0.0));
  const int steps = 64;
  float metres = c.thickness / rise / float(steps);
  float depth = 0.0;
  float heights = 0.0;
  // what is left of it then is no step of the 255; only who is among them asks how high they are
  for (int i = 0; i < steps && c.cover > 0.0 && (depth < 8.0 || c.isUp != 0); i++) {
    float t = (float(i) + 0.5) * metres;
    float more = metres * cloudShade(c, at + aside * t, rise * t, clamp(metres, 24.0, 59.0), 0.0);
    depth += more;
    heights += more * (float(i) + 0.5) / float(steps);
  }
  imageStore(storages[push.target], texel, vec4(c.share * exp(-depth), depth > 0.0 ? min(2.0 * heights / depth, 1.0) : 0.0, 0.0, 0.0));
}
