// gives: void main()
// takes: cloud_high_push, cloud_march, cloud_ways, table

// the thin layer with the air before it
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  CloudField c = push.field.at[0];
  float side = float(imageSize(storages[push.target]).x);
  vec3 direction = cloudWayOf((vec2(texel) + 0.5) / side * 2.0 - 1.0);
  CloudSeen seen = cloudsHigh(c, direction, 2.0 / side);
  vec3 light = vec3(0.0);
  if (seen.through < 1.0) {
    vec3 added;
    vec3 share = clear_airShare(c.sky, c.from, c.from + direction * seen.metres, added);
    light = seen.light * share + (1.0 - seen.through) * added;
  }
  imageStore(storages[push.target], texel, vec4(light * c.scale, seen.through));
}
