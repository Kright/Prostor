// gives: void main()
// takes: air, eye_tables, mirrored_push, sky_numbers, table

// Light of a round patch of directions, `radius` radians. The horizon is an edge: a patch that lies on it has a part of each side, or a few points of a lobe that go over
// it at once would draw a line on a rough wall
vec3 patchSeen(SkyEye eye, vec3 direction, float radius) {
  SkyWay way = skyWayTo(eye, direction);
  float share = clamp(0.5 + 0.5 * way.above / radius, 0.0, 1.0);
  if (share == 0.0 || share == 1.0) return skySeen(push.seen, eye.linear, way, 1);

  SkyWay sky = skyWayAt(eye, way.around, 0.5 * (way.above + radius));
  SkyWay ground = skyWayAt(eye, way.around, 0.5 * (way.above - radius));
  return mix(skySeen(push.seen, eye.linear, ground, 1), skySeen(push.seen, eye.linear, sky, 1), share);
}

// what a rough mirror sees that looks along its normal: the mean over the lobe of GGX
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skyMirroredSize))) return;

  SkyEye eye = push.eye.at[0];
  float part = 2.0 * float(texel.y) / float(skyMirroredSize.y - 1) - 1.0;
  float around = float(texel.x) / float(skyMirroredSize.x);
  vec3 normal = skyDirection(eye, around, skyAboveOf(eye, part));
  vec3 side = vec3(cos(2.0 * skyPi * around + eye.azimuth), 0.0, -sin(2.0 * skyPi * around + eye.azimuth));
  vec3 upwards = cross(normal, side);

  const int count = 128;
  float alpha = push.roughness * push.roughness;
  vec4 sum = vec4(0.0);
  for (int i = 0; i < count; i++) {
    float share = (float(i) + 0.5) / float(count);
    float turn = 2.0 * skyPi * float(bitfieldReverse(uint(i))) / 4294967296.0;
    float cosine = sqrt((1.0 - share) / (1.0 + (alpha * alpha - 1.0) * share));
    float sine = sqrt(max(1.0 - cosine * cosine, 0.0));
    vec3 halfway = normal * cosine + (side * cos(turn) + upwards * sin(turn)) * sine;
    vec3 direction = 2.0 * cosine * halfway - normal;
    float weight = dot(direction, normal);
    if (weight <= 0.0) continue;

    // one of `count` equal shares of the lobe
    float narrow = 1.0 + (alpha * alpha - 1.0) * cosine * cosine;
    sum += vec4(patchSeen(eye, direction, 2.0 * narrow / (alpha * sqrt(float(count)))), 1.0) * weight;
  }
  imageStore(storages[push.target], texel, vec4(sum.rgb / sum.w, 1.0));
}
