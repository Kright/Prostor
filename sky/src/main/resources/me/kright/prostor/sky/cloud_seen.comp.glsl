// gives: void main()
// takes: air, cloud_air, cloud_seen_push, cloud_ways, eye_tables, sky_numbers, table

// The sky with clouds in the place of what the eye sees of a clear one, for the tables that are made of that: what rough mirrors see and the light of it all
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skySeenSize))) return;

  CloudField c = push.field.at[0];
  SkyData sky = SkyDataRef(c.sky).at[0];
  bool isGround;
  vec2 around = skySplitOf(texel, skySeenSize, isGround);
  float above = skyAboveOf(sky.eye, around.y);
  vec3 direction = skyDirection(sky.eye, around.x, above);
  SkyWay way = SkyWay(around.x, isGround ? min(above, -1e-7) : above, isGround ? min(around.y, -1e-7) : around.y);
  vec3 nits;
  if (c.isUp != 0) {
    // small pictures of all there is around
    vec4 low = textureLod(sampler2D(textures[nonuniformEXT(direction.y < 0.0 ? push.lower : push.low)], samplers[c.linear]), cloudPlace(vec3(direction.x, abs(direction.y), direction.z)), 0.0);
    if (isGround) {
      nits = cloudGround(cloudAirOf(push.air, c.linear, c.scale), sky, way, direction.y);
    } else {
      vec4 high = textureLod(sampler2D(textures[push.high], samplers[c.linear]), cloudPlace(direction), 3.0);
      nits = skySeen(sky.seen, sky.eye.linear, way, 1) / sky.eye.scale * high.a + high.rgb / c.scale;
    }
    nits = nits * low.a + low.rgb / c.scale;
  } else if (isGround) {
    CloudAir air = cloudAirOf(push.air, c.linear, c.scale);
    nits = cloudGround(air, sky, way, direction.y);
  } else {
    // a texel of this table is so wide
    const float width = 2.0 * skyPi / float(skySeenSize.x);
    vec2 at = cloudPlace(direction);
    vec4 high = textureLod(sampler2D(textures[push.high], samplers[c.linear]), at, log2(max(width * 0.35 * float(textureSize(sampler2D(textures[push.high], samplers[c.linear]), 0).x), 1.0)));
    vec4 low = textureLod(sampler2D(textures[push.low], samplers[c.linear]), at, log2(max(width * 0.35 * float(textureSize(sampler2D(textures[push.low], samplers[c.linear]), 0).x), 1.0)));
    nits = (skySeen(sky.seen, sky.eye.linear, way, 1) / sky.eye.scale * high.a + high.rgb / c.scale) * low.a + low.rgb / c.scale;
  }
  imageStore(storages[push.target], texel, vec4(max(nits, 0.0) * sky.eye.scale, 1.0));
}
