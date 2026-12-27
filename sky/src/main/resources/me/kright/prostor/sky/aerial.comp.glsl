// gives: void main()
// takes: aerial_push, air, eye_tables, march, sky_numbers, table

// The light of the air before a place over the share that this air takes away, and that over the same for the whole ray: this goes evenly
// with distance where the light alone does not. A tile for each distance, one column wider than it is, for the first is the last.
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (texel.x > skyAerialSize.x || texel.y >= skyAerialSize.y) return;

  SkyEye eye = push.eye.at[0];
  bool isGround;
  vec2 way = skySplitOf(texel, skyAerialSize, isGround);
  float above = skyAboveOf(eye, way.y);
  vec3 direction = skyDirection(eye, way.x, above);
  SkyRay ray = skyRayOf(eye, direction, isGround ? min(above, -1e-7) : above);

  vec3 gathered[skySlices];
  vec4 meansHere = airBetween(eye.planet, eye.height, eye.height);
  gathered[0] = skySource(eye, ray, 0.0, meansHere) / max(airExtinction(eye.planet, meansHere), vec3(1e-20));

  const int inside = 2;
  vec3 light = vec3(0.0);
  vec3 through = vec3(1.0);
  float from = 0.0;
  for (int k = 1; k < skySlices; k++) {
    for (int i = 1; i <= inside; i++) {
      float part = (float(k - 1) + float(i) / float(inside)) / float(skySlices - 1);
      float to = ray.end * part * part * part;
      skyGather(eye, ray, from, to, light, through);
      from = to;
    }
    gathered[k] = light / max(airTaken(airDepth(eye.planet, eye.height, ray.rise, from)), vec3(1e-20));
  }
  for (int k = 0; k < skySlices; k++) {
    ivec2 tile = ivec2(k % skySlicesAcross, k / skySlicesAcross) * ivec2(skyAerialSize.x + 1, skyAerialSize.y);
    imageStore(storages[push.target], tile + texel, vec4(min(gathered[k] / max(gathered[skySlices - 1], vec3(1e-30)), vec3(60000.0)), 1.0));
  }
}
