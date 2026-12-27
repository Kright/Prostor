// gives: void main()
// takes: cloud_march, cloud_raw_push, cloud_ways, table

// a small picture of both layers without the air before them, for what they light
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  CloudField c = push.field.at[0];
  float side = float(imageSize(storages[push.target]).x);
  vec3 direction = cloudWayOf((vec2(texel) + 0.5) / side * 2.0 - 1.0);
  CloudSeen low = cloudsAlong(c, direction, 48, 2.0 / side, 0.0);
  CloudSeen high = cloudsHigh(c, direction, 2.0 / side);
  imageStore(storages[push.target], texel, vec4((low.light + low.through * high.light) * c.scale, low.through * high.through));
}
