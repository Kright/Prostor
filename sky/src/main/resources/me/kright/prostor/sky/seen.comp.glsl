// gives: void main()
// takes: air, eye_tables, march, seen_push, sky_numbers, table

// What the eye sees of the air alone, over the share of light that this air takes away: it changes little across the horizon.
// And what it sees of the air with the ground behind it
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skySeenSize))) return;

  SkyEye eye = push.eye.at[0];
  bool isGround;
  vec2 way = skySplitOf(texel, skySeenSize, isGround);
  float above = skyAboveOf(eye, way.y);
  vec3 direction = skyDirection(eye, way.x, above);
  SkyRay ray = skyRayOf(eye, direction, isGround ? min(above, -1e-7) : above);

  AirMarch march = airMarch(eye.planet, eye.height, ray.rise, ray.end, 16, push.steps);
  vec3 light = vec3(0.0);
  vec3 through = vec3(1.0);
  float from = 0.0;
  for (int k = 1; k <= march.before + march.after; k++) {
    float to = airStep(march, k);
    skyGather(eye, ray, from, to, light, through);
    from = to;
  }
  vec3 behind = isGround ? skyGround(eye, push.groundLight, ray) : eye.planet.nightLight;
  vec3 taken = airTaken(airDepth(eye.planet, eye.height, ray.rise, ray.end));
  imageStore(storages[push.air], texel, vec4(light / max(taken, vec3(1e-20)) * eye.scale, 1.0));
  imageStore(storages[push.whole], texel, vec4((light + through * behind) * eye.scale, 1.0));
}
